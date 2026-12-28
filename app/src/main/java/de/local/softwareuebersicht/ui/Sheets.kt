package de.local.softwareuebersicht.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.local.softwareuebersicht.*
import de.local.softwareuebersicht.core.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun BottomSheet(onClose: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true); val scope = rememberCoroutineScope()
    ModalBottomSheet(onClose, sheetState = state, containerColor = cs.background, contentColor = cs.onSurface) {
        content { scope.launch { state.hide() }.invokeOnCompletion { onClose() } }
    }
}

@Composable
fun Sheets(st: AppState, files: Files) {
    val s = st.sheet ?: return
    key(s) {
        BottomSheet({ if (st.sheet == s) st.sheet = null }) { close ->
            when (s) {
                Sheet.Settings -> Settings(st, files)
                Sheet.Snaps -> Snaps(st)
                is Sheet.Rate -> Rate(st, s, close)
                is Sheet.Costs -> Costs(st, s)
            }
        }
    }
}

@Composable private fun Title(t: String, modifier: Modifier = Modifier) = Text(t, modifier.padding(24.dp, 0.dp, 24.dp, 8.dp).semantics { heading() }, style = ty.headlineSmall)
@Composable private fun Act(icon: String, label: String, first: Boolean = false, last: Boolean = false, color: Color = cs.onSurface, sub: String? = null, onClick: () -> Unit) = Seg(first, last, onClick) {
    Icn(icon, tint = if (color == cs.onSurface) cs.onSurfaceVariant else color)
    Column(Modifier.weight(1f)) { Text(label, color = color); if (sub != null) Small(sub) }
}

@Composable
private fun Settings(st: AppState, files: Files) = Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
    Title("Einstellungen")
    Column(Modifier.padding(horizontal = 16.dp)) {
        Header("Helligkeit")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("auto" to "System", "light" to "Hell", "dark" to "Dunkel").forEachIndexed { i, (k, l) -> SegmentedButton(st.mode == k, { st.setTheme(m = k) }, SegmentedButtonDefaults.itemShape(i, 3), icon = {}) { Text(l) } }
        }
        Gap(16.dp); Header("Farbe" + (HUES[st.hue]?.let { " · $it" } ?: ""))
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(12.dp), maxItemsInEachRow = 4) {
            HUES.forEach { (h, l) ->
                val on = st.hue == h
                val bg = if (h == HUE_SYSTEM) androidx.compose.ui.res.colorResource(android.R.color.system_accent1_500) else hs(h, .16, 48)
                Box(Modifier.weight(1f), Alignment.Center) {
                    Box(Modifier.size(48.dp).clip(if (on) RoundedCornerShape(32) else CircleShape).background(bg).clickable(role = Role.RadioButton) { st.setTheme(h = h) }.semantics { contentDescription = "Farbe $l"; selected = on }, Alignment.Center) {
                        if (on) Icn("check", tint = Color.White) else if (h == HUE_SYSTEM) Icn("phone", tint = Color.White)
                    }
                }
            }
        }
        Gap(20.dp); Header("Sicherung")
        Act("share", "Sicherung teilen (CSV)", first = true, onClick = files::share)
        Act("down", "Als CSV exportieren") { files.export(true) }
        Act("down", "Als JSON exportieren") { files.export(false) }
        Act("up", "CSV oder JSON importieren", onClick = files::import)
        val auto = st.autoFolder
        Act("renew", "Automatische Sicherung", sub = st.autoError.ifEmpty { if (auto.isEmpty()) "Aus – antippen und Ordner wählen" else "An · Ordner „${AutoBackup.folderName(android.net.Uri.parse(auto))}“" }, onClick = files::autoFolder)
        Act("restore", "Frühere Stände", last = true, onClick = st::openSnaps)
        val b = st.backupDate
        Small("Alle Daten liegen nur in dieser App auf dem Handy. Letzte Sicherung: ${if (b.isEmpty()) "noch nie" else deDate(b) + if (st.changedSinceBackup) ", seitdem geändert" else ", aktuell"}.", Modifier.padding(12.dp, 12.dp, 12.dp, 16.dp))
        Header("Erinnerung")
        SwitchRow("Vor Jahresabbuchungen erinnern", st.remind, sub = if (st.remindBlocked) "Gesperrt: Benachrichtigungen sind in den Android-Einstellungen aus" else "14 Tage und 1 Tag vorher als Benachrichtigung", onChange = files::reminders)
        Gap()
        Act("trash", "Alle Daten löschen", first = true, last = true, color = cs.error) { st.wipe() }
    }
}

@Composable
private fun Snaps(st: AppState) {
    val l = remember { st.snaps().map { it to (runCatching { clean(parseJson(it.data), todayIso()).data.software.size }.getOrNull()) } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 16.dp)) {
        Title("Frühere Stände", Modifier.offset((-16).dp))
        Small("Die letzten 5 Stände, automatisch aufgehoben. Sie liegen nur in dieser App und ersetzen keine Sicherung.", Modifier.padding(8.dp, 0.dp, 8.dp, 16.dp))
        l.forEachIndexed { i, (s, n) -> Act("restore", s.why, i == 0, i == l.lastIndex, sub = "${deDate(s.time.take(10))}, ${s.time.drop(11)} Uhr" + if (n != null) " · $n Software" else "") { st.restoreSnap(s) } }
        Gap(16.dp)
        Act("trash", "Frühere Stände löschen", first = true, last = true, color = cs.error) { st.clearSnaps() }
    }
}

@Composable
private fun Costs(st: AppState, s: Sheet.Costs) {
    val total = s.items.sumOf { it.v }
    Title("Alle Ausgaben in ${s.c}")
    Small("Gesamt ${money(total, s.c)}", Modifier.padding(24.dp, 0.dp, 24.dp, 16.dp))
    LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 16.dp)) {
        itemsIndexed(s.items) { k, i ->
            Seg(k == 0, k == s.items.lastIndex, { st.go(i.route) }) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(PALETTE.getOrElse(k) { REST_COLOR }))
                Text(i.name, Modifier.weight(1f)); Text(money(i.v, s.c))
                Small(if (i.v / total < .01) "< 1 %" else "${(i.v / total * 100).roundToInt()} %", Modifier.widthIn(min = 40.dp), align = TextAlign.End)
            }
        }
    }
}

/** Unbewertete Software nacheinander bewerten. */
@Composable
private fun Rate(st: AppState, sheet: Sheet.Rate, close: () -> Unit) {
    val ids = sheet.ids; var k by sheet::pos
    val s = ids.getOrNull(k)?.let(st.calc::sw)
    if (s == null) { LaunchedEffect(Unit) { close() }; return }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 16.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Tile(s, 48.dp, cs.background); Text(s.name, Modifier.weight(1f).semantics { heading() }, style = ty.headlineSmall) }
        Small(listOf("${k + 1} von ${ids.size}", TYPES.getValue(s.type), st.calc.where(s)).filter { it.isNotEmpty() }.joinToString(" · ") + if (s.note.isNotBlank()) "\n${s.note}" else "", Modifier.padding(8.dp, 8.dp, 8.dp, 16.dp))
        // Tippen auf den aktuellen Wert setzt ihn zurück; das übernimmt AppState.rate
        Seg(true, false) { Texts("Bewertung", "wie sehr ich sie mag"); Stars(s.rating, "rating") { st.rate(s, "rating", it) } }
        Seg(false, true) { Texts("Wichtigkeit", "wie sehr ich sie brauche"); Stars(s.imp, "imp") { st.rate(s, "imp", it) } }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(8.dp)) {
            TextButton(close) { Text("Fertig") }; Spacer(Modifier.weight(1f))
            if (k > 0) TextButton({ k-- }) { Text("Zurück") }
            Button({ if (k + 1 >= ids.size) close() else k++ }) { Text(if (s.rating > 0 || s.imp > 0) "Weiter" else "Überspringen") }
        }
    }
}
