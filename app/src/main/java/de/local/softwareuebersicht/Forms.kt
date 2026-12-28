package de.local.softwareuebersicht

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.local.softwareuebersicht.core.*
import kotlinx.serialization.json.*

/** Zustand eines geöffneten Formulars. [origin] = Art und IDs, um es nach einem Neustart wieder zu öffnen. */
abstract class Form(val st: AppState, val title: String, val saveLabel: String = "Speichern") {
    val key = "form" + Env.uid()
    var error by mutableStateOf<String?>(null)
    /** zählt Fehlversuche, damit auch derselbe Fehler erneut nach oben scrollt */
    var attempts by mutableIntStateOf(0); private set
    private var initial = emptyList<String>()
    abstract val origin: List<String>
    private var busy = false
    protected abstract fun snap(): List<String>
    protected abstract fun restore(l: List<String>)
    /** Filtertext der Auswahllisten; zählt nicht als Änderung */
    var filter by mutableStateOf("")
    fun saveDraft(): String = buildJsonArray { listOf(initial, snap(), listOf(filter)).forEach { l -> addJsonArray { l.forEach { add(it) } } } }.toString()
    fun loadDraft(t: String) {
        val (a, b, f) = Json.parseToJsonElement(t).jsonArray.map { l -> l.jsonArray.map { it.jsonPrimitive.content } }
        restore(b); initial = a; filter = f[0]
    }
    /** true = gespeichert, Formular schließen */
    protected abstract suspend fun save(): Boolean
    fun start() { initial = snap() }
    val dirty get() = snap() != initial
    protected fun no(m: String): Boolean { error = m; attempts++; return false }
    suspend fun submit() {
        if (busy) return
        busy = true
        try { error = null; if (save() && st.form === this) st.closeForm() } finally { busy = false }
    }
}

class DeviceForm(st: AppState, val o: Device?) : Form(st, if (o == null) "Gerät hinzufügen" else "Gerät bearbeiten") {
    var name by mutableStateOf(o?.name.orEmpty()); var maker by mutableStateOf(o?.maker.orEmpty())
    var type by mutableStateOf(o?.type.orEmpty()); var since by mutableStateOf(o?.since.orEmpty())
    var price by mutableStateOf(o?.price?.takeIf { it > 0 }?.let(::editAmount).orEmpty()); var c by mutableStateOf(o?.c ?: "EUR")
    var note by mutableStateOf(o?.note.orEmpty())
    override val origin = listOf("dev", o?.id.orEmpty(), "")
    override fun snap() = listOf(name, maker, type, since, price, c, note)
    override fun restore(l: List<String>) { name = l[0]; maker = l[1]; type = l[2]; since = l[3]; price = l[4]; c = l[5]; note = l[6] }
    override suspend fun save(): Boolean {
        if (name.isBlank()) return no("Bitte einen Namen eingeben.")
        val p = parseAmount(price) ?: return no("Der Preis ist keine gültige Zahl.")
        val d = Device(o?.id ?: Env.uid(), name.trim(), maker.trim(), type.trim(), since, p, c, note, o?.unused ?: false)
        val l = st.data.devices
        st.commit(st.data.copy(devices = if (o == null) l + d else l.map { if (it.id == d.id) d else it }))
        return true
    }
}

/** Zeile im Installations-Editor; [id] leer = neu. */
data class Row(val id: String, val dev: String, val host: String, val name: String, val key: String = Env.uid())

class SoftwareForm(st: AppState, val o: Sw?, type: String = "app", preset: List<Row> = emptyList(), url: String = "", title: String = "") :
    Form(st, if (o == null) "Software hinzufügen" else "Software bearbeiten") {
    var name by mutableStateOf(o?.name ?: title); var type by mutableStateOf(o?.type ?: type); private set
    var since by mutableStateOf(o?.since.orEmpty())
    var foss by mutableStateOf(o?.foss ?: false); var free by mutableStateOf(o?.free ?: false)
    var murl by mutableStateOf(o?.murl ?: url); var durl by mutableStateOf(o?.durl.orEmpty())
    var rating by mutableStateOf(o?.rating ?: 0); var imp by mutableStateOf(o?.imp ?: 0)
    var note by mutableStateOf(o?.note.orEmpty())
    val rows = mutableStateListOf<Row>().apply { addAll(if (o == null) preset else st.calc.installsOf(o).map { Row(it.id, it.dev, it.host, it.name) }) }
    /** Auch andere Software als Betriebssysteme als Ziel anbieten */
    var allTargets by mutableStateOf(this.type == "ext" || rows.any { r -> st.calc.inst(r.host)?.let { st.calc.sw(it).type != "os" } == true })
    /** Die Software selbst und alles darunter scheiden als Ziel aus (Zirkelschutz) */
    val excluded = if (o == null) emptySet() else st.calc.desc(o) + o.id

    fun pickType(t: String) { type = t; if (t == "ext") allTargets = true }
    fun target(r: Row) = if (r.dev.isNotEmpty()) st.calc.devName(r.dev) else st.calc.inst(r.host)?.let(st.calc::label) ?: "?"
    fun count(dev: String, host: String) = rows.count { if (dev.isNotEmpty()) it.dev == dev else it.host == host }
    fun add(dev: String, host: String) { val k = count(dev, host); rows += Row("", dev, host, if (k > 0) "Instanz ${k + 1}" else ""); error = null }

    /** Schon vorhandene bzw. ähnliche Einträge zum getippten Namen; true = gleicher Name. */
    fun similar(): Pair<Boolean, List<Sw>> {
        if (name.isBlank()) return false to emptyList()
        val same = st.calc.dups(name, o?.id); val v = norm(name)
        return if (same.isNotEmpty()) true to same
        else false to if (v.length > 2 && o == null) st.data.software.filter { v in norm(it.name) }.sortedWith(st.calc.comparator("abc")).take(4) else emptyList()
    }

    override val origin = listOf("sw", o?.id.orEmpty(), "")
    override fun snap() = listOf(name, type, since, "$foss", "$free", murl, if (foss) durl else "", "$rating", "$imp", note,
        buildJsonArray { rows.forEach { addJsonArray { add(it.id); add(it.dev); add(it.host); add(it.name) } } }.toString())
    override fun restore(l: List<String>) {
        name = l[0]; since = l[2]; foss = l[3] == "true"; free = l[4] == "true"; murl = l[5]; durl = l[6]; rating = l[7].toInt(); imp = l[8].toInt(); note = l[9]
        rows.clear(); rows += Json.parseToJsonElement(l[10]).jsonArray.map { x -> x.jsonArray.map { it.jsonPrimitive.content }.let { Row(it[0], it[1], it[2], it[3]) } }
        pickType(l[1])
    }
    override suspend fun save(): Boolean {
        val calc = st.calc; val n = name.trim()
        if (n.isEmpty()) return no("Bitte einen Namen eingeben.")
        val m = webUrl(murl); val d = if (foss) webUrl(durl) else ""
        if (m.isNotEmpty() && !isUrl(m)) return no("Die Herstellerwebseite ist keine gültige Adresse.")
        if (d.isNotEmpty() && !isUrl(d)) return no("Der Spendenlink ist keine gültige Adresse.")
        if (type == "ext" && rows.none { it.host.isNotEmpty() }) return no("Extensions müssen mindestens einer anderen Software zugeordnet sein.")
        if (rows.any { r -> calc.inst(r.host)?.sid in excluded }) return no("Zirkelbezug: Software kann nicht sich selbst oder ihrer eigenen untergeordneten Software zugeordnet werden.")
        val keep = rows.map { it.id }.toSet()
        val dep = o?.let { calc.installsOf(it) }.orEmpty().filter { it.id !in keep }.flatMap(calc::kidsOf)
        if (dep.isNotEmpty()) return no("Auf entfernten Installationen laufen noch: ${dep.map { calc.sw(it).name }.distinct().take(5).joinToString(", ")}. Ordne diese Software zuerst neu zu oder lösche sie.")
        val same = calc.dups(n, o?.id).firstOrNull()
        if (same != null && (o == null || norm(o.name) != norm(n))) {
            val w = calc.where(same).let { if (it.isEmpty()) "" else " · $it" }
            if (!st.confirm("Gibt es schon", "„${same.name}“ ist bereits eingetragen (${TYPES[same.type]}$w). Soll es wirklich einen zweiten Eintrag geben?", "Trotzdem speichern")) return false
        }
        val bad = o?.let { calc.exps(it) }.orEmpty().filter { it.k !in allowed(foss, free) }
        if (bad.isNotEmpty() && !st.confirm("Ausgaben löschen?", "${bad.size} bestehende Ausgabe(n) passen nicht zu „Kostenlos“/„Open Source“ und werden gelöscht.", "Löschen", true)) return false
        val s = Sw(o?.id ?: Env.uid(), n, type, since, foss, free, m, d, rating, imp, note, o?.unused ?: false)
        val x = st.data; val names = rows.filter { it.id.isNotEmpty() }.associate { it.id to it.name.trim() }
        st.commit(x.copy(
            software = if (o == null) x.software + s else x.software.map { if (it.id == s.id) s else it },
            installs = x.installs.filter { it.sid != s.id || it.id in names }.map { i -> names[i.id]?.let { i.copy(name = it) } ?: i } +
                rows.filter { it.id.isEmpty() }.map { Inst(Env.uid(), s.id, it.dev, it.host, it.name.trim()) },
            expenses = x.expenses - bad.toSet(),
        ))
        return true
    }
}

class ExpenseForm(st: AppState, val s: Sw, val o: Exp?, kind: String) : Form(st, if (o == null) "Ausgabe hinzufügen" else "Ausgabe bearbeiten") {
    var k by mutableStateOf(o?.k ?: kind); var a by mutableStateOf(o?.a?.let(::editAmount).orEmpty()); var c by mutableStateOf(o?.c ?: "EUR")
    var d by mutableStateOf(o?.d ?: st.today); var subR by mutableStateOf(if (o?.r == "y") "y" else "m")
    var donR by mutableStateOf(if (o?.k == "don") o.r else "once"); var e by mutableStateOf(o?.e.orEmpty())
    val repeats get() = k == "sub" || k == "don" && donR != "once"
    override val origin = listOf("exp", s.id, o?.id.orEmpty())
    override fun snap() = listOf(k, a, c, d, subR, donR, e)
    override fun restore(l: List<String>) { k = l[0]; a = l[1]; c = l[2]; d = l[3]; subR = l[4]; donR = l[5]; e = l[6] }
    override suspend fun save(): Boolean {
        val amount = parseAmount(a) ?: return no("Der Betrag ist keine gültige Zahl.")
        if (amount <= 0) return no("Der Betrag muss größer als 0 sein.")
        if (!isIso(d)) return no("Bitte ein Datum eingeben.")
        var end = if (repeats) e else ""
        if (end.isNotEmpty() && end < d) return no("Das Ende liegt vor dem Beginn.")
        if (repeats && s.unused && (end.isEmpty() || end > todayIso())) end = maxOf(todayIso(), d)
        val x = Exp(o?.id ?: Env.uid(), s.id, k, amount, c, d, if (k == "sub") subR else if (k == "don") donR else "once", end)
        val l = st.data.expenses
        st.commit(st.data.copy(expenses = if (o == null) l + x else l.map { if (it.id == x.id) x else it }))
        return true
    }
    fun delete() { st.closeForm(); st.commit(st.data.copy(expenses = st.data.expenses.filter { it.id != o!!.id }), "Ausgabe gelöscht") }
}

class AssignForm(st: AppState, targetId: String, target: String, val dev: Device?, val hosts: List<Inst>, val candidates: List<Sw>) : Form(st, "Zu „$target“ zuordnen") {
    var picked by mutableStateOf(emptySet<String>()); var scope by mutableStateOf(emptySet<String>())
    override val origin = listOf("asg", targetId, "")
    // IDs enthalten nie Leerzeichen (geprüft beim Laden)
    override fun snap() = listOf(picked.sorted().joinToString(" "), scope.sorted().joinToString(" "))
    override fun restore(l: List<String>) {
        val (p, s) = l.map { t -> t.split(" ").filter { it.isNotEmpty() }.toSet() }
        picked = p; scope = s
    }
    override suspend fun save(): Boolean {
        if (picked.isEmpty()) return no("Wähle mindestens eine Software.")
        val on = if (hosts.size > 1) hosts.filter { it.id in scope } else hosts
        if (dev == null && on.isEmpty()) return no("Wähle mindestens eine Installation.")
        val all = st.data.installs
        val new = candidates.filter { it.id in picked }.flatMap { s ->
            if (dev != null) listOf(Inst(Env.uid(), s.id, dev = dev.id)) else on.map { Inst(Env.uid(), s.id, host = it.id) }
        }.filter { n -> all.none { it.sid == n.sid && it.dev == n.dev && it.host == n.host } }
        st.commit(st.data.copy(installs = all + new))
        return true
    }
}

class MergeForm(st: AppState, val a: Sw, val candidates: List<Sw>) : Form(st, "„${a.name}“ zusammenführen", "Weiter") {
    var to by mutableStateOf("")
    override val origin = listOf("mrg", a.id, "")
    override fun snap() = listOf(to)
    override fun restore(l: List<String>) { to = l[0] }
    override suspend fun save(): Boolean {
        val b = st.calc.sw(to) ?: return no("Wähle den Eintrag, der bleiben soll.")
        if (!st.confirm("Zusammenführen?", "„${a.name}“ geht in „${b.name}“ auf. Installationen, Ausgaben und fehlende Angaben werden übernommen, der Eintrag „${a.name}“ verschwindet.", "Zusammenführen")) return false
        st.keep("Vor dem Zusammenführen von „${a.name}“")
        val new = merge(st.data, a, b)
        st.closeForm(); st.go("/s/${b.id}"); st.commit(new, "Zusammengeführt")
        return true
    }
}

private fun editAmount(v: Double) = numText(v).replace('.', ',')
