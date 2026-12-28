package de.local.softwareuebersicht

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.AtomicFile
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.net.toUri
import de.local.softwareuebersicht.core.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File
import java.time.LocalTime

class App : Application() {
    val state by lazy { AppState(this) }
}

/** Wird aufgerufen, sobald beim Teilen eine Ziel-App gewählt wurde. */
class SharedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = (context.applicationContext as App).state.backedUp()
}

/** Eintrag im Verlauf. Routen: „/“, „/sw“, „/st“, „/d/ID“ (Gerät), „/s/ID“ (Software), „/i/ID“ (Installation). */
data class Entry(val route: String, val key: String) {
    val kind get() = route.split("/")[1]
    val id get() = route.split("/").getOrElse(2) { "" }
    val isTab get() = id.isEmpty()
}
private fun tabEntry(route: String) = Entry(route, "tab$route")

data class Btn(val label: String, val value: Int, val danger: Boolean = false)
class Ask(val title: String, val text: String, val buttons: List<Btn>, val result: CompletableDeferred<Int> = CompletableDeferred())
data class Snap(val time: String, val why: String, val data: String)

sealed interface Sheet {
    data object Settings : Sheet
    data object Snaps : Sheet
    class Rate(val ids: List<String>) : Sheet { var pos by mutableIntStateOf(0) }
    data class Costs(val c: String, val items: List<CostItem>) : Sheet
}
data class CostItem(val name: String, val v: Double, val route: String)

data class Filter(
    val type: String = "", val foss: Boolean = false, val active: Boolean = false, val unused: Boolean = false,
    val q: String = "", val dev: String = "", val check: String = "",
)

/** Der gesamte App-Zustand; lebt so lange wie der Prozess und übersteht damit Drehen usw. */
class AppState(private val app: Application) {
    val scope = MainScope()
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val file = AtomicFile(File(app.filesDir, "data.json"))
    private val snapFile = AtomicFile(File(app.filesDir, "snapshots.json"))

    var calc by mutableStateOf(Calc(Data(), todayIso())); private set
    val data get() = calc.data
    val today get() = calc.today
    var loadError by mutableStateOf<String?>(null); private set

    // Darstellung
    var mode by mutableStateOf(prefs.getString("mode", "auto")!!); private set
    var hue by mutableStateOf(prefs.getInt("hue", 215)); private set

    // Oberfläche
    var stack by mutableStateOf(listOf(tabEntry("/"))); private set
    var forward by mutableStateOf(true); private set
    var form by mutableStateOf<Form?>(null); private set
    var sheet by mutableStateOf<Sheet?>(null)
    var ask by mutableStateOf<Ask?>(null); private set
    var sort by mutableStateOf("imp")
    var deep by mutableStateOf(false)
    var filter by mutableStateOf(Filter())
    val snackbar = SnackbarHostState()
    private var snackJob: Job? = null

    init { load() }

    // ---- Speicher ----
    private fun load() {
        val raw = try { if (file.baseFile.exists()) String(file.readFully()) else null } catch (e: Exception) {
            loadError = "Der Speicher ist nicht lesbar (${e.message})."; return
        } ?: return
        try {
            val r = clean(parseJson(raw), todayIso())
            calc = Calc(r.data, todayIso())
            if (r.notes.isNotEmpty()) { persist(r.data); info("Daten angepasst", r.notes.take(8).joinToString("\n")) }
        } catch (e: Exception) { loadError = e.message ?: "Unbekannter Fehler" }
    }
    fun rawData(): String = runCatching { String(file.readFully()) }.getOrDefault("")

    private fun write(f: AtomicFile, text: String): Boolean {
        val out = try { f.startWrite() } catch (_: Exception) { return false }
        return try { out.write(text.toByteArray()); f.finishWrite(out); true } catch (_: Exception) { f.failWrite(out); false }
    }
    private fun persist(d: Data): Boolean = write(file, toJson(d)).also { if (!it) snack("Speichern fehlgeschlagen: Speicher voll oder gesperrt.") }

    /** Übernimmt einen neuen Datenstand. Mit [message] erscheint eine Snackbar mit „Rückgängig“. */
    fun commit(new: Data, message: String? = null) {
        hideSnack() // ein älteres „Rückgängig“ würde sonst auch diese Änderung verwerfen
        val prev = data; val now = todayIso()
        // aus leerem oder defektem Zustand heraus könnte die letzte Sicherung die einzige gute Kopie sein
        if (loadError != null || prev.isEmpty) protectBackups()
        if (loadError != null) { runCatching { file.baseFile.copyTo(File(app.filesDir, "data-defekt.json"), true) }; loadError = null }
        // erste Änderung des Tages: Stand vom Vortag aufheben
        else if (prefs.getString("day", "") != now) { keep("Vor der ersten Änderung am ${deDate(now)}"); prefs.edit { putString("day", now) } }
        calc = Calc(new, now)
        prune()
        if (persist(new) && message != null) snack(message) { commit(prev); snack("Rückgängig gemacht") }
    }
    /** Erinnerung eingeschaltet, aber Benachrichtigungen sind in Android gesperrt */
    var remindBlocked by mutableStateOf(false); private set
    /** Neuer Tag? Dann alle Berechnungen erneuern. */
    fun tick() {
        remindBlocked = remind && !app.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        if (todayIso() != today) calc = Calc(data, todayIso()) }

    // ---- Frühere Stände ----
    fun snaps(): List<Snap> = runCatching {
        Json.parseToJsonElement(String(snapFile.readFully())).jsonArray.map { o ->
            fun s(k: String) = o.jsonObject[k]!!.jsonPrimitive.content
            Snap(s("t"), s("w"), s("d"))
        }
    }.getOrDefault(emptyList())
    /** Vor einem Austausch des ganzen Datenbestands: Die heutige automatische Sicherung bleibt dann neben der nächsten stehen. */
    private fun keepAll(why: String) { keep(why); protectBackups() }
    private fun protectBackups() = prefs.edit { putString("autoOwn", autoOwn().joinToString("\n") { "alt|" + it.substringAfter("|") }) }
    private fun autoOwn() = prefs.getString("autoOwn", "")!!.lines().filter { it.isNotEmpty() }
    fun keep(why: String) {
        if (data.isEmpty) return
        val now = toJson(data); val l = snaps()
        if (l.firstOrNull()?.data == now) return
        val new = listOf(Snap("${todayIso()} ${LocalTime.now().toString().take(5)}", why, now)) + l
        write(snapFile, buildJsonArray { new.take(5).forEach { addJsonObject { put("t", it.time); put("w", it.why); put("d", it.data) } } }.toString())
    }
    fun openSnaps() {
        if (snaps().isEmpty()) {
            sheet = null
            info("Frühere Stände", "Noch keine vorhanden. Die App hebt den Stand automatisch auf: einmal am Tag vor der ersten Änderung sowie vor Importen, Löschungen und Zusammenführungen.")
        } else openSheet(Sheet.Snaps)
    }
    fun restoreSnap(s: Snap) = scope.launch {
        sheet = null
        val w = "${deDate(s.time.take(10))}, ${s.time.drop(11)} Uhr"
        if (!confirm("Stand wiederherstellen?", "Deine Daten werden auf den Stand vom $w zurückgesetzt. Der jetzige Stand wird vorher aufgehoben.", "Wiederherstellen")) return@launch
        try {
            val d = clean(parseJson(s.data), todayIso()).data
            keepAll("Vor dem Wiederherstellen"); tab("/"); commit(d, "Stand wiederhergestellt")
        } catch (e: DataError) { info("Wiederherstellen fehlgeschlagen", e.message!!) }
    }
    fun clearSnaps() = scope.launch {
        sheet = null
        if (confirm("Frühere Stände löschen?", "Deine aktuellen Daten bleiben unverändert.", "Löschen", true)) snapFile.delete()
    }

    // ---- Sicherung ----
    private fun sig() = toJson(data).let { "${it.length}.${it.hashCode()}" }
    var backupDate by mutableStateOf(prefs.getString("backup", "")!!); private set
    private var backupSig by mutableStateOf(prefs.getString("backupSig", "")!!)
    val changedSinceBackup get() = backupSig != sig()
    fun backedUp(of: String = sig()) {
        backupDate = todayIso(); backupSig = of
        prefs.edit { putString("backup", backupDate); putString("backupSig", backupSig) }
    }
    /** Ordner der automatischen Sicherung (leer = aus) und die letzte Fehlermeldung dazu. */
    var autoFolder by mutableStateOf(prefs.getString("autoFolder", "")!!); private set
    var autoError by mutableStateOf(prefs.getString("autoError", "")!!); private set
    private var autoJob: Job? = null
    fun useAutoFolder(uri: String) {
        val r = app.contentResolver; val rw = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            if (uri.isNotEmpty()) r.takePersistableUriPermission(uri.toUri(), rw)
            if (autoFolder.isNotEmpty() && autoFolder != uri) runCatching { r.releasePersistableUriPermission(autoFolder.toUri(), rw) }
        } catch (_: SecurityException) { return info("Nicht möglich", "Dieser Ordner lässt sich nicht dauerhaft verwenden. Wähle bitte einen anderen.") }
        autoFolder = uri; autoError = ""
        prefs.edit { putString("autoFolder", uri); putString("autoError", ""); remove("autoSig"); remove("autoOwn") }
        if (uri.isNotEmpty()) autoBackup(true)
    }
    /** Läuft beim Verlassen der App, wenn sich seit der letzten automatischen Sicherung etwas geändert hat. */
    fun autoBackup(tell: Boolean = false) {
        if (autoFolder.isEmpty() || loadError != null || data.isEmpty || autoJob?.isActive == true) return
        val s = sig()
        if (prefs.getString("autoSig", "") == s) return
        val text = toJson(data, true); val folder = autoFolder; val day = todayIso()
        autoJob = scope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { AutoBackup.write(app, folder.toUri(), day, text) } }
            val err = res.exceptionOrNull()
            if (folder != autoFolder) return@launch
            autoError = if (err == null) "" else "Automatische Sicherung fehlgeschlagen. Gibt es den Ordner noch?"
            prefs.edit { putString("autoError", autoError); if (err == null) putString("autoSig", s) }
            if (err == null) {
                val (keep, drop) = AutoBackup.rotate(autoOwn(), day, res.getOrThrow())
                prefs.edit { putString("autoOwn", keep.joinToString("\n")) }
                withContext(Dispatchers.IO) { drop.forEach { AutoBackup.delete(app, folder.toUri(), it.substringAfter("|")) } }
            }
            if (err == null) backedUp(s)
            if (tell) snack(if (err == null) "Automatische Sicherung ist an" else autoError)
        }
    }
    var remind by mutableStateOf(prefs.getBoolean("remind", false)); private set
    fun useReminders(on: Boolean) {
        remind = on; prefs.edit { putBoolean("remind", on) }; tick()
        Reminders.schedule(app, on); if (on) Reminders.check(app, this)
    }
    fun import(name: String, text: String) = scope.launch {
        try {
            val now = todayIso()
            val (r, mix) = withContext(Dispatchers.Default) { clean(parseFile(name, text), now).let { it to blend(data, it.data) } }
            val d = r.data
            val full = "${d.devices.size} Geräte, ${d.software.size} Software, ${d.installs.size} Installationen, ${d.expenses.size} Ausgaben."
            val hints = if (r.notes.isEmpty()) "" else "\n\nHinweise:\n" + r.notes.take(8).joinToString("\n")
            if (loadError != null || data.isEmpty) {
                if (confirm("Daten importieren?", full + hints, "Importieren")) commit(d, if (loadError == null) "Daten importiert" else null)
                return@launch
            }
            val new = mix.second.toString()
            val w = modal("Daten importieren?", "In der Datei: $full\n\n" +
                (if (new.isEmpty()) "Darin steht nichts, was du nicht schon hast."
                else "Neu für dich: $new. „Nur Neues ergänzen“ übernimmt genau das und lässt deine Einträge, wie sie sind. Was du hier gelöscht hast, kommt dabei zurück.") +
                "\n\n„Alles ersetzen“ überschreibt alle vorhandenen Daten.$hints",
                listOfNotNull(Btn("Abbrechen", 0), Btn("Alles ersetzen", 2, true), if (new.isEmpty()) null else Btn("Nur Neues ergänzen", 1)))
            if (w == 0) return@launch
            keepAll("Vor dem Import")
            if (w == 2) commit(d, "Daten importiert") else commit(clean(parseJson(toJson(mix.first)), now).data, "Ergänzt: $new")
        } catch (e: CancellationException) { throw e } catch (e: Exception) { info("Import fehlgeschlagen", e.message ?: "Die Datei ist nicht lesbar.") }
    }
    fun wipe() = scope.launch {
        sheet = null
        if (!confirm("Alle Daten löschen?", "Alle Geräte, Software und Ausgaben werden entfernt. Der jetzige Stand bleibt unter „Frühere Stände“ erhalten, bis du ihn dort löschst.", "Alles löschen", true)) return@launch
        keepAll("Vor „Alle Daten löschen“"); tab("/"); commit(Data(), "Alle Daten gelöscht")
    }
    fun setTheme(m: String = mode, h: Int = hue) { mode = m; hue = h; prefs.edit { putString("mode", m); putInt("hue", h) } }

    // ---- Dialoge und Snackbar ----
    suspend fun modal(title: String, text: String, buttons: List<Btn>): Int {
        hideSnack(); ask?.result?.complete(0)
        val a = Ask(title, text, buttons)
        ask = a
        return try { a.result.await() } finally { if (ask === a) ask = null }
    }
    suspend fun confirm(title: String, text: String, ok: String, danger: Boolean = false) =
        modal(title, text, listOf(Btn("Abbrechen", 0), Btn(ok, 1, danger))) == 1
    fun info(title: String, text: String) { scope.launch { modal(title, text, listOf(Btn("OK", 1))) } }

    fun hideSnack() { snackJob?.cancel(); snackJob = null }
    fun snack(text: String, undo: (() -> Unit)? = null) {
        hideSnack()
        val am = app.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        val ms = if (undo != null) 4000 else 2500
        val shown = am.getRecommendedTimeoutMillis(ms, if (undo != null) 4 or 2 else 2).toLong()
        snackJob = scope.launch {
            val r = withTimeoutOrNull(shown) { snackbar.showSnackbar(text, undo?.let { "Rückgängig" }, duration = SnackbarDuration.Indefinite) }
            if (r == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }

    // ---- Navigation ----
    fun valid(e: Entry) = e.isTab || when (e.kind) {
        "d" -> calc.dev(e.id) != null; "s" -> calc.sw(e.id) != null; "i" -> calc.inst(e.id) != null; else -> false
    }
    private fun prune() {
        if (filter.dev.isNotEmpty() && calc.dev(filter.dev) == null) filter = filter.copy(dev = "")
        val s = stack.filter(::valid).let { l -> l.filterIndexed { i, e -> i == 0 || l[i - 1].route != e.route } }; if (s != stack) { forward = false; stack = s.ifEmpty { listOf(tabEntry("/")) } } }
    fun go(route: String) {
        val e = Entry(route, Env.uid())
        if (!valid(e) || stack.last().route == route) return
        hideSnack(); sheet = null; forward = true; stack = stack + e
    }
    fun tab(route: String) {
        if (stack.last().route == route) return
        hideSnack(); forward = true
        stack = if (route == "/") listOf(tabEntry("/")) else listOf(tabEntry("/"), tabEntry(route))
    }
    fun back() { if (stack.size > 1) { hideSnack(); forward = false; stack = stack.dropLast(1) } }

    /** Seiten, Filter und offenes Formular als Text, damit sie auch ein Beenden im Hintergrund überstehen. */
    fun saveUi(): String = buildJsonObject {
        putJsonArray("stack") { stack.forEach { add(it.route); add(it.key) } }
        putJsonArray("filter") { filter.run { listOf(type, "$foss", "$active", "$unused", q, dev, check) }.forEach { add(it) } }
        put("sort", sort); put("deep", deep)
        form?.let { f -> putJsonArray("form") { f.origin.forEach { add(it) } }; put("draft", f.saveDraft()) }
    }.toString()
    private var fresh = true
    /** Stellt [saveUi] wieder her, aber nur in einem neu gestarteten Prozess; sonst ist der Zustand noch aktuell. */
    fun restoreUi(saved: String?) {
        if (!fresh) return
        fresh = false
        val text = saved ?: prefs.getString("draft", null)
        if (text == null || loadError != null) return
        runCatching {
            val o = Json.parseToJsonElement(text).jsonObject
            fun l(k: String) = o[k]?.jsonArray?.map { it.jsonPrimitive.content }
            stack = l("stack")!!.chunked(2) { Entry(it[0], it[1]) }.filter(::valid).ifEmpty { stack }
            l("filter")!!.let { filter = Filter(it[0], it[1] == "true", it[2] == "true", it[3] == "true", it[4], it[5], it[6]) }
            sort = o["sort"]!!.jsonPrimitive.content; deep = o["deep"]!!.jsonPrimitive.boolean
            prune()
            val (kind, a, b) = l("form") ?: return
            when (kind) {
                "dev" -> if (a.isEmpty() || calc.dev(a) != null) openForm(DeviceForm(this, calc.dev(a)))
                "sw" -> if (a.isEmpty() || calc.sw(a) != null) openForm(SoftwareForm(this, calc.sw(a)))
                "exp" -> calc.sw(a)?.let { s -> val x = calc.exps(s).find { it.id == b }; openForm(ExpenseForm(this, s, x, x?.k ?: allowed(s).firstOrNull() ?: return)) }
                "asg" -> assignTo(calc.dev(a) ?: calc.inst(a) ?: calc.sw(a) ?: return)
                "mrg" -> openMerge(calc.sw(a) ?: return)
            }
            form?.loadDraft(o["draft"]!!.jsonPrimitive.content)
        }
    }

    /** Von außen angestoßen: App-Verknüpfungen und „Teilen“ einer Webadresse. */
    fun openRoute(route: String) = scope.launch {
        if (loadError == null && quitForm()) { ask?.result?.complete(0); go(route) }
    }
    fun openExternal(make: () -> Form) = scope.launch {
        if (loadError != null) snack("Erst wenn deine Daten wieder lesbar sind, lässt sich etwas hinzufügen.")
        if (loadError == null && quitForm()) { ask?.result?.complete(0); openForm(make()) }
    }
    fun showChecked(key: String) { filter = Filter(check = key)
        // aus der Statistik kommend führt „Zurück“ wieder dorthin
        if (stack.last().route == "/st") { hideSnack(); forward = true; stack = stack + tabEntry("/sw") } else tab("/sw")
    }
    fun openSheet(s: Sheet) { hideSnack(); sheet = s }

    fun openForm(f: Form) { hideSnack(); sheet = null; f.start(); form = f }
    fun closeForm() { form = null; prefs.edit { remove("draft") } }
    /** Ungespeicherte Eingaben auch dann aufheben, wenn Android die App samt Fenster verwirft. */
    fun keepDraft() = if (loadError != null) Unit else prefs.edit { if (form?.dirty == true) putString("draft", saveUi()) else remove("draft") }
    /** Schließt das Formular; fragt bei ungespeicherten Änderungen nach. */
    suspend fun quitForm(): Boolean {
        val f = form ?: return true
        if (f.dirty && !confirm("Änderungen verwerfen?", "Deine Eingaben sind noch nicht gespeichert.", "Verwerfen", true)) return false
        closeForm(); return true
    }

    // ---- Aktionen ----
    fun rate(s: Sw, field: String, n: Int) = editSw(s.id) {
        if (field == "imp") it.copy(imp = if (it.imp == n) 0 else n) else it.copy(rating = if (it.rating == n) 0 else n)
    }
    private fun editSw(id: String, f: (Sw) -> Sw) = commit(data.copy(software = data.software.map { if (it.id == id) f(it) else it }))
    fun restore(o: Any) = when (o) {
        is Device -> commit(data.copy(devices = data.devices.map { if (it.id == o.id) it.copy(unused = false) else it }))
        is Sw -> editSw(o.id) { it.copy(unused = false) }
        else -> Unit
    }

    /** „Löschen“ = nicht mehr genutzt: Zuordnungen und Kosten bleiben, laufende Zahlungen enden heute. */
    fun drop(o: Any) = scope.launch {
        val name = (o as? Device)?.name ?: (o as Sw).name
        fun future(x: Exp) = o is Sw && x.sid == o.id && x.k != "once" && x.r != "once" && x.d > todayIso()
        val text = "„$name“ wird als „nicht mehr genutzt“ markiert. " + if (o is Device) "Die Software auf dem Gerät und sein Preis bleiben erhalten."
        else "Zuordnungen und Ausgaben bleiben erhalten, laufende Abos und Dauerspenden enden heute." +
            if (data.expenses.any(::future)) " Geplante Zahlungen, die noch nicht begonnen haben, entfallen." else ""
        if (!confirm("Nicht mehr genutzt?", text, "Markieren")) return@launch
        closeForm()
        val msg = "Als „nicht mehr genutzt“ markiert"
        if (o is Device) { commit(data.copy(devices = data.devices.map { if (it.id == o.id) it.copy(unused = true) else it }), msg); return@launch }
        val t = todayIso(); val rest = data.expenses.filterNot(::future)
        val lastSub = rest.filter { it.sid == (o as Sw).id && it.k == "sub" }.sortedBy { it.d }.lastOrNull()
        commit(data.copy(
            software = data.software.map { if (it.id == (o as Sw).id) it.copy(unused = true) else it },
            expenses = rest.map { if (it === lastSub || it.sid == (o as Sw).id && it.k == "don" && it.r != "once") cap(it, t) else it },
        ), msg)
    }

    fun kill(o: Any) = scope.launch {
        val name = (o as? Device)?.name ?: (o as Sw).name
        val dep = if (o is Device) calc.directOn(o) else calc.installsOf(o as Sw).flatMap(calc::kidsOf)
        val names = dep.map { calc.sw(it).name }.distinct()
        if (names.isNotEmpty()) {
            info("Löschen nicht möglich", "„$name“ hat noch ${names.size} zugeordnete Software (${names.take(5).joinToString(", ")}${if (names.size > 5) " …" else ""}).\nDie Zuordnung bleibt erhalten – ordne die Software zuerst neu zu oder lösche sie.")
            return@launch
        }
        if (!confirm("Endgültig löschen?", "„$name“ wird endgültig gelöscht." + if (o is Sw) " Alle Ausgaben und Installationen dieser Software werden ebenfalls entfernt." else "", "Löschen", true)) return@launch
        closeForm(); keep("Vor dem Löschen von „$name“")
        commit(if (o is Device) data.copy(devices = data.devices.filter { it.id != o.id }) else data.copy(
            software = data.software.filter { it.id != (o as Sw).id }, installs = data.installs.filter { it.sid != (o as Sw).id }, expenses = data.expenses.filter { it.sid != (o as Sw).id },
        ), "Endgültig gelöscht")
    }

    /** „Vorhandene zuordnen“ für ein Gerät, eine Installation oder eine Software (dann ggf. mit Auswahl der Installation). */
    fun assignTo(o: Any) {
        val dev = o as? Device
        val s = if (o is Inst) calc.sw(o) else o as? Sw
        val hosts = when (o) { is Inst -> listOf(o); is Sw -> calc.installsOf(o); else -> emptyList() }
        if (dev == null && hosts.isEmpty()) return snack("Lege zuerst eine Installation von „${s!!.name}“ an.")
        val bad = if (s == null) emptySet() else calc.ancs(s) + s.id
        val l = data.software.filter { x ->
            x.id !in bad && !(if (dev != null) calc.installsOf(x).any { it.dev == dev.id } else hosts.all { h -> calc.kidsOf(h).any { it.sid == x.id } })
        }.sortedWith(calc.byTypeThenName)
        if (l.isEmpty()) return snack("Keine weitere Software zum Zuordnen vorhanden.")
        openForm(AssignForm(this, (dev?.id ?: (o as? Inst)?.id ?: s!!.id), dev?.name ?: if (o is Inst) calc.label(o) else s!!.name, dev, hosts, l))
    }
    fun openMerge(a: Sw) {
        val no = calc.desc(a) + calc.ancs(a) + a.id; val same = calc.dups(a.name, a.id).map { it.id }.toSet()
        val l = data.software.filter { it.id !in no }.sortedWith(compareByDescending<Sw> { it.id in same }.then(calc.comparator("abc")))
        if (l.isEmpty()) snack("Kein anderer Eintrag zum Zusammenführen vorhanden.") else openForm(MergeForm(this, a, l))
    }
}
