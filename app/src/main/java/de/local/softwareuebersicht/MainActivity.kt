package de.local.softwareuebersicht

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.local.softwareuebersicht.core.*
import de.local.softwareuebersicht.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

val LocalLinks = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Export, Import und Teilen über die Systemdialoge – ganz ohne Speicher-Berechtigung. */
class Files(private val a: ComponentActivity, private val st: AppState) {
    private val csv = a.registerForActivityResult(CreateDocument("text/csv")) { save(it) { toCsv(st.data) } }
    private val json = a.registerForActivityResult(CreateDocument("application/json")) { save(it) { toJson(st.data, true) } }
    private val raw = a.registerForActivityResult(CreateDocument("application/json")) { save(it, false) { st.rawData() } }
    private val folder = a.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) st.useAutoFolder(it.toString()) }
    private val notify = a.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) st.useReminders(true)
        else st.info("Benachrichtigungen sind aus", "Erlaube sie unter Android-Einstellungen → Apps → Software → Benachrichtigungen und schalte die Erinnerung dann erneut ein.")
    }
    fun reminders(on: Boolean) { if (on) launch { notify.launch(android.Manifest.permission.POST_NOTIFICATIONS) } else st.useReminders(false) }
    fun autoFolder() {
        if (st.autoFolder.isEmpty()) return launch { folder.launch(null) }
        st.sheet = null
        st.scope.launch {
            when (st.modal("Automatische Sicherung", "Beim Verlassen der App werden Änderungen im Ordner „${AutoBackup.folderName(Uri.parse(st.autoFolder))}“ gesichert: in der Regel eine JSON-Datei je Tag, die neuesten 7 bleiben erhalten.",
                listOf(Btn("Ausschalten", 1, true), Btn("Anderer Ordner", 2), Btn("OK", 0)))) { 1 -> st.useAutoFolder(""); 2 -> launch { folder.launch(null) } }
        }
    }
    private val open = a.registerForActivityResult(OpenDocument()) { uri -> if (uri != null) read(uri) }

    private fun launch(f: () -> Unit) { st.sheet = null; try { f() } catch (_: ActivityNotFoundException) { st.info("Nicht möglich", "Auf diesem Gerät fehlt die Dateiauswahl.") } }
    fun export(asCsv: Boolean) = launch { if (asCsv) csv.launch("software-${todayIso()}.csv") else json.launch("software-${todayIso()}.json") }
    fun saveRaw() = launch { raw.launch("rohdaten.json") }
    fun import() = launch { open.launch(arrayOf("*/*")) }

    private fun save(uri: Uri?, backup: Boolean = true, text: () -> String) {
        if (uri == null) return
        st.scope.launch {
            try {
                val t = text()
                withContext(Dispatchers.IO) { (a.applicationContext.contentResolver.openOutputStream(uri, "wt") ?: error("Datei nicht beschreibbar")).use { it.write(t.toByteArray()) } }
                if (backup) st.backedUp()
                st.snack("Datei gespeichert")
            } catch (e: Exception) { st.info("Export fehlgeschlagen", e.message ?: "Die Datei konnte nicht geschrieben werden.") }
        }
    }
    private fun read(uri: Uri) = st.scope.launch {
        try {
            val r = a.applicationContext.contentResolver
            val (name, text) = withContext(Dispatchers.IO) {
                val n = r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
                val b = (r.openInputStream(uri) ?: error("Datei nicht lesbar")).use { it.readNBytes(MAX + 1) }
                if (b.size > MAX) error("Die Datei ist zu groß.")
                n to String(b)
            }
            st.import(name, text)
        } catch (e: Exception) { st.info("Import fehlgeschlagen", e.message ?: "Die Datei konnte nicht gelesen werden.") }
    }
    fun share() = launch {
        val f = File(a.cacheDir, "share/software-${todayIso()}.csv").apply { parentFile!!.deleteRecursively(); parentFile!!.mkdirs(); writeText(toCsv(st.data)) }
        val uri = FileProvider.getUriForFile(a, "${a.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(f.name, uri)
        val done = PendingIntent.getBroadcast(a, 0, Intent(a, SharedReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        a.startActivity(Intent.createChooser(send, null, done.intentSender))
    }
    private companion object { const val MAX = 20_000_000 }
}

class MainActivity : ComponentActivity() {
    private val st by lazy { (application as App).state }

    // Die App ist deutsch; Datumsauswahl und Systembausteine sollen es auch auf anders eingestellten Handys sein
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Configuration().apply { setLocale(Locale.GERMANY) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        st.restoreUi(savedInstanceState?.getString("ui"))
        // nur beim echten Start, nicht beim Drehen oder Öffnen aus „Letzte Apps“
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handle(intent)
        val files = Files(this, st)
        enableEdgeToEdge()
        setContent {
            val dark = st.mode == "dark" || st.mode == "auto" && isSystemInDarkTheme()
            LaunchedEffect(dark) {
                val clear = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
                enableEdgeToEdge(style, style)
                window.isNavigationBarContrastEnforced = false
            }
            AppTheme(st.hue, dark) { CompositionLocalProvider(LocalLinks provides ::openLink) { Root(st, files) } }
        }
    }
    override fun onResume() { super.onResume(); st.tick() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); st.saveUi().let { if (it.length < 200_000) outState.putString("ui", it) } }
    override fun onStop() { super.onStop(); if (!isChangingConfigurations) { st.keepDraft(); st.autoBackup() } }
    companion object { const val OPEN = "de.local.softwareuebersicht.OPEN" }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent) {
        when (i.action) {
            OPEN -> i.getStringExtra("route")?.let(st::openRoute)
            "de.local.softwareuebersicht.ADD_SOFTWARE" -> st.openExternal { SoftwareForm(st, null) }
            "de.local.softwareuebersicht.ADD_DEVICE" -> st.openExternal { DeviceForm(st, null) }
            Intent.ACTION_SEND -> {
                val (url, title) = parseShared(i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty(), i.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty())
                if (url.isEmpty() && title.isEmpty()) st.snack("Darin steckt keine Webadresse.")
                else st.openExternal { SoftwareForm(st, null, url = url, title = title) }
            }
        }
    }

    private fun openLink(url: String) = try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) } catch (_: Exception) { st.snack("Keine App zum Öffnen der Adresse gefunden.") }
}

@Composable
fun Root(st: AppState, files: Files) = Surface(Modifier.fillMaxSize(), color = cs.background) {
    val err = st.loadError
    if (err != null) { Broken(st, files, err); AskDialog(st); return@Surface }
    val holder = rememberSaveableStateHolder()
    val form = st.form; val entry = st.stack.last()
    BackHandler(form == null && st.stack.size > 1) { st.back() }
    BackHandler(form != null) { st.scope.launch { st.quitForm() } }
    // Gemerkte Scrollpositionen verlassener Seiten freigeben
    val known = remember { HashSet<String>() }
    LaunchedEffect(st.stack, form) {
        val live = st.stack.map { it.key } + listOfNotNull(form?.key); known += live
        (known - live.toSet()).filter { !it.startsWith("tab") }.forEach { holder.removeState(it); known -= it }
    }
    AnimatedContent(form ?: entry, contentKey = { if (it is Form) it.key else (it as Entry).key }, transitionSpec = {
        val a = initialState; val b = targetState
        when {
            b is Form -> (fadeIn(tween(200)) + slideInVertically(tween(280)) { it / 12 }) togetherWith fadeOut(tween(120))
            a is Form -> fadeIn(tween(200)) togetherWith (fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 12 })
            (a as Entry).isTab && (b as Entry).isTab -> fadeIn(tween(200)) togetherWith fadeOut(tween(120))
            else -> { val s = if (st.forward) 1 else -1
                (fadeIn(tween(220)) + slideInHorizontally(tween(280)) { s * it / 8 }) togetherWith (fadeOut(tween(120)) + slideOutHorizontally(tween(280)) { -s * it / 8 }) }
        }
    }, label = "Seite") { x ->
        holder.SaveableStateProvider(if (x is Form) x.key else (x as Entry).key) {
            if (x is Form) FormScreen(st, x) else when ((x as Entry).kind) {
                "" -> HomePage(st, x); "sw" -> SoftwarePage(st, x); "st" -> StatsPage(st, x); "d" -> DevicePage(st, x); else -> DetailPage(st, x)
            }
        }
    }
    Sheets(st, files)
    AskDialog(st)
}

@Composable
private fun AskDialog(st: AppState) {
    val a = st.ask ?: return
    AlertDialog({ a.result.complete(0) }, {
        FlowRow(horizontalArrangement = Arrangement.End) {
            a.buttons.forEach { b -> TextButton({ a.result.complete(b.value) }, colors = if (b.danger) ButtonDefaults.textButtonColors(contentColor = cs.error) else ButtonDefaults.textButtonColors()) { Text(b.label) } }
        }
    }, title = { Text(a.title) }, text = { Text(a.text, Modifier.verticalScroll(rememberScrollState())) })
}

@Composable
private fun Broken(st: AppState, files: Files, err: String) = Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
    Header("Daten nicht lesbar")
    Seg(true, true) { Small(err) }
    FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { TonalBtn("Rohdaten sichern", "down", files::saveRaw); TonalBtn("Import", "up", files::import) }
    Spacer(Modifier.weight(1f)); SnackbarHost(st.snackbar)
}
