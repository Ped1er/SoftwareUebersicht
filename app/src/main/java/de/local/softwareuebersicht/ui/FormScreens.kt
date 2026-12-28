package de.local.softwareuebersicht.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.local.softwareuebersicht.*
import de.local.softwareuebersicht.core.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun FormScreen(st: AppState, f: Form) = Scaffold(
    Modifier.imePadding(),
    topBar = {
        Row(Modifier.background(cs.background).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).fillMaxWidth().heightIn(min = 64.dp).padding(8.dp, 6.dp, 16.dp, 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IconBtn("close", "Schließen", cs.onSurface) { st.scope.launch { st.quitForm() } }
            Text(f.title, Modifier.weight(1f).semantics { heading() }, style = ty.titleLarge, maxLines = 3)
            Button({ st.scope.launch { f.submit() } }) { Text(f.saveLabel) }
        }
    },
    snackbarHost = { SnackbarHost(st.snackbar) }, containerColor = cs.background, contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
) { pad ->
    Box(Modifier.fillMaxSize().padding(pad), Alignment.TopCenter) {
        when (f) {
            is AssignForm -> Picker(f, f.filter, { f.filter = it }, f.candidates, { it.id in f.picked }, true, { s -> f.picked = if (s.id in f.picked) f.picked - s.id else f.picked + s.id }, { TYPES.getValue(it.type) }) {
                if (f.hosts.size > 1) item("scope") {
                    Header("Auf welchen Installationen?")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.hosts.forEach { h -> ToggleChip(st.calc.label(h), h.id in f.scope) { f.error = null; f.scope = if (h.id in f.scope) f.scope - h.id else f.scope + h.id } } }
                    Gap(16.dp)
                }
                item("h") { Header("Vorhandene Software wählen" + if (f.picked.isEmpty()) "" else " · ${f.picked.size} gewählt") }
            }
            is MergeForm -> Picker(f, f.filter, { f.filter = it }, f.candidates, { it.id == f.to }, false, { f.to = it.id }, { s -> listOf(TYPES.getValue(s.type), st.calc.where(s)).filter { it.isNotEmpty() }.joinToString(" · ") }) {
                item("h") { Header("Welcher Eintrag soll bleiben?") }
            }
            else -> {
                val scroll = rememberScrollState()
                LaunchedEffect(f.attempts) { if (f.error != null) scroll.animateScrollTo(0) }
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(scroll).padding(16.dp, 4.dp, 16.dp, 32.dp), Arrangement.spacedBy(16.dp)) {
                    ErrorBox(f.error)
                    when (f) { is DeviceForm -> DeviceFields(st, f); is SoftwareForm -> SoftwareFields(st, f); is ExpenseForm -> ExpenseFields(f); else -> Unit }
                }
            }
        }
    }
}

@Composable
private fun ErrorBox(e: String?) = AnimatedVisibility(e != null) {
    var last by remember { mutableStateOf("") }
    if (e != null) last = e
    Text(last, Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.errorContainer).padding(16.dp, 12.dp).semantics { liveRegion = LiveRegionMode.Assertive }, cs.onErrorContainer, style = ty.bodyMedium)
}

/** Durchsuchbare Softwareliste mit Einzel- oder Mehrfachauswahl. */
@Composable
private fun Picker(
    f: Form, q: String, onQ: (String) -> Unit, all: List<Sw>, on: (Sw) -> Boolean, multi: Boolean, toggle: (Sw) -> Unit, sub: (Sw) -> String, head: LazyListScope.() -> Unit,
) = Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp)) {
    ErrorBox(f.error)
    if (all.size > 8) SearchField(q, "Filtern …", Modifier.padding(vertical = 8.dp), onQ)
    val l = all.filter { it.name.contains(q.trim(), true) }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
        head()
        itemsIndexed(l, { _, s -> "row-${s.id}" }) { i, s ->
            Seg(i == 0, i == l.lastIndex, { f.error = null; toggle(s) }, Modifier.semantics { selected = on(s) }, if (on(s)) cs.secondaryContainer else xc.card) {
                Tile(s, ring = if (on(s)) cs.secondaryContainer else xc.card); Texts(s.name, sub(s))
                if (multi) Checkbox(on(s), null) else RadioButton(on(s), null)
            }
        }
        if (l.isEmpty()) item("none") { Seg(true, true) { Small("Keine Treffer") } }
    }
}

// ---- Felder ----
@Composable
private fun Field(f: Form, label: String, v: String, keyboard: KeyboardType = KeyboardType.Text, multi: Boolean = false, sentence: Boolean = false, set: (String) -> Unit) = OutlinedTextField(
    v, { set(it); f.error = null }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = !multi, minLines = if (multi) 3 else 1, shape = RoundedCornerShape(12.dp),
    keyboardOptions = KeyboardOptions(if (sentence) KeyboardCapitalization.Sentences else KeyboardCapitalization.None, keyboardType = keyboard, imeAction = if (multi) ImeAction.Default else ImeAction.Next, autoCorrectEnabled = sentence),
)

@Composable
private fun DateField(f: Form, label: String, v: String, clearable: Boolean = true, set: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(deDate(v), {}, Modifier.fillMaxWidth(), readOnly = true, label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(12.dp), interactionSource = tapSource { open = true },
        trailingIcon = { if (clearable && v.isNotEmpty()) IconBtn("close", "$label: Datum entfernen") { set(""); f.error = null } else IconBtn("drop", "$label: Datum wählen") { open = true } })
    if (open) {
        val state = rememberDatePickerState((if (v.isEmpty()) LocalDate.now() else LocalDate.parse(v)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), yearRange = 1900..2100)
        DatePickerDialog({ open = false }, {
            TextButton({ state.selectedDateMillis?.let { set(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()); f.error = null; open = false } }, enabled = state.selectedDateMillis != null) { Text("OK") }
        }, dismissButton = { TextButton({ open = false }) { Text("Abbrechen") } }) { DatePicker(state, Modifier.verticalScroll(rememberScrollState())) }
    }
}

@Composable
private fun Segments(f: Form, label: String, options: Map<String, String>, v: String, set: (String) -> Unit) = Column {
    Text(label, Modifier.padding(start = 12.dp, bottom = 6.dp), cs.onSurfaceVariant, style = ty.labelLarge)
    if (bigFont) options.entries.forEachIndexed { i, (k, l) ->
        Seg(i == 0, i == options.size - 1, { set(k); f.error = null }, Modifier.semantics { selected = k == v }, minHeight = 52.dp) { Text(l, Modifier.weight(1f)); RadioButton(k == v, null) }
    } else SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.entries.forEachIndexed { i, (k, l) -> SegmentedButton(k == v, { set(k); f.error = null }, SegmentedButtonDefaults.itemShape(i, options.size), icon = {}) { Text(l, maxLines = 1) } }
    }
}

@Composable
private fun DeleteBtn(label: String, danger: Boolean = true, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) cs.error else cs.primary)) { Text(label) }

@Composable
private fun DeviceFields(st: AppState, f: DeviceForm) {
    Field(f, "Name", f.name, sentence = true) { f.name = it }
    Field(f, "Hersteller", f.maker, sentence = true) { f.maker = it }
    Field(f, "Typ (z. B. Smartphone, Laptop)", f.type, sentence = true) { f.type = it }
    DateField(f, "Wird benutzt seit", f.since) { f.since = it }
    Field(f, "Preis", f.price, KeyboardType.Decimal) { f.price = it }
    Segments(f, "Währung", CURRENCIES, f.c) { f.c = it }
    Field(f, "Notiz", f.note, multi = true, sentence = true) { f.note = it }
    f.o?.let { o -> DeleteBtn(if (o.unused) "Endgültig löschen" else "Löschen (nicht mehr genutzt)") { if (o.unused) st.kill(o) else st.drop(o) } }
}

@Composable
private fun ExpenseFields(f: ExpenseForm) {
    val kinds = allowed(f.s)
    if (kinds.size > 1) Segments(f, "Art", KINDS.filterKeys { it in kinds }, f.k) { f.k = it } else Text(KINDS.getValue(f.k), style = ty.titleMedium)
    Field(f, "Betrag", f.a, KeyboardType.Decimal) { f.a = it }
    Segments(f, "Währung", CURRENCIES, f.c) { f.c = it }
    if (f.k == "sub") Segments(f, "Abbuchung", REPEATS - "once", f.subR) { f.subR = it }
    if (f.k == "don") Segments(f, "Wiederholung", REPEATS, f.donR) { f.donR = it }
    DateField(f, if (f.repeats) "Beginn" else "Datum", f.d, false) { f.d = it }
    if (f.repeats) DateField(f, "Endet am (leer = läuft weiter)", f.e) { f.e = it }
    if (f.k == "sub") Small("Preisänderung? Lege ein weiteres Abo mit neuem Beginn an – das bisherige läuft automatisch bis dahin.", Modifier.padding(horizontal = 12.dp))
    if (f.o != null) DeleteBtn("Ausgabe löschen", onClick = f::delete)
}

@Composable
private fun SoftwareFields(st: AppState, f: SoftwareForm) {
    var targets by remember { mutableStateOf(false) }
    Column {
        Field(f, "Name", f.name, sentence = true) { f.name = it }
        // Beim Tippen zeigen, ob es die Software (oder etwas Ähnliches) schon gibt
        val (same, l) = remember(f.name, st.calc) { f.similar() }
        if (l.isNotEmpty()) {
            Small(if (same) "Schon eingetragen – antippen zum Öffnen:" else "Ähnliche Einträge:", Modifier.padding(12.dp, 8.dp, 0.dp, 0.dp))
            FlowRow(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) { l.forEach { s -> FilterChip(same, { st.scope.launch { if (st.quitForm()) st.go("/s/${s.id}") } }, { Text(s.name) }) } }
        }
    }
    var typeOpen by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(typeOpen, { typeOpen = it }) {
        OutlinedTextField(TYPES.getValue(f.type), {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable), readOnly = true, label = { Text("Typ") }, singleLine = true,
            shape = RoundedCornerShape(12.dp), leadingIcon = { Icn(TYPE_ICONS.getValue(f.type)) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeOpen) })
        ExposedDropdownMenu(typeOpen, { typeOpen = false }) {
            TYPES.forEach { (k, v) -> DropdownMenuItem({ Text(v) }, { f.pickType(k); f.error = null; typeOpen = false }, leadingIcon = { Icn(TYPE_ICONS.getValue(k)) }, contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding) }
        }
    }
    Column {
        Header("Wo läuft diese Software?")
        if (f.rows.isEmpty()) Seg(true, false) { Small("Noch keine Installation – füge unten ein Ziel hinzu.") }
        f.rows.forEachIndexed { i, r ->
            key(r.key) {
                Seg(i == 0, false) {
                    Column(Modifier.weight(1f)) {
                        Text(f.target(r))
                        TextField(r.name, { f.rows[i] = r.copy(name = it); f.error = null }, Modifier.fillMaxWidth(), placeholder = { Text("Eigener Name (optional)", style = ty.bodyMedium) }, singleLine = true, textStyle = ty.bodyMedium,
                            colors = TextFieldDefaults.colors(focusedContainerColor = xc.field, unfocusedContainerColor = xc.field, unfocusedIndicatorColor = cs.outlineVariant), shape = RoundedCornerShape(8.dp, 8.dp))
                    }
                    IconBtn("close", "${f.target(r)} entfernen") { f.rows.removeAt(i); f.error = null }
                }
            }
        }
        Seg(false, true, { targets = true }) { Icn("add", tint = cs.primary); Text("Installation hinzufügen", color = cs.primary, style = ty.titleMedium) }
    }
    DateField(f, "Benutzt seit", f.since) { f.since = it }
    Column {
        SwitchRow("Open Source", f.foss, last = false) { f.foss = it; f.error = null }
        SwitchRow("Kostenlos", f.free, first = false, last = false) { f.free = it; f.error = null }
        RateRow("Bewertung", "wie sehr ich sie mag", f.rating, "rating", false, false) { f.rating = it }
        RateRow("Wichtigkeit", "wie sehr ich sie brauche", f.imp, "imp", false, true) { f.imp = it }
    }
    Field(f, "Herstellerwebseite", f.murl, KeyboardType.Uri) { f.murl = it }
    if (f.foss) Field(f, "Spendenlink", f.durl, KeyboardType.Uri) { f.durl = it }
    Field(f, "Notiz", f.note, multi = true, sentence = true) { f.note = it }
    f.o?.let { o ->
        DeleteBtn("Mit anderem Eintrag zusammenführen …", false) { st.scope.launch { if (st.quitForm()) st.openMerge(st.calc.sw(o.id) ?: return@launch) } }
        DeleteBtn(if (o.unused) "Endgültig löschen" else "Löschen (nicht mehr genutzt)") { if (o.unused) st.kill(o) else st.drop(o) }
    }
    if (targets) TargetSheet(st, f) { targets = false }
}

@Composable
fun RateRow(title: String, sub: String, v: Int, field: String, first: Boolean, last: Boolean, set: (Int) -> Unit) = Seg(first, last) {
    Texts(title, sub); Stars(v, field) { set(if (it == v) 0 else it) }
}

/** Ziel antippen = Installation hinzufügen; mehrfach antippen = mehrere Instanzen. */
@Composable
private fun TargetSheet(st: AppState, f: SoftwareForm, onClose: () -> Unit) = BottomSheet(onClose) { close ->
    var q by remember { mutableStateOf("") }
    val calc = st.calc
    val hosts = remember(calc) { st.data.installs.filter { it.sid !in f.excluded }.sortedWith(calc.hostOrder) }
    val devs = remember(calc) { st.data.devices.sortedWith { a, b -> Env.compare.compare(a.name, b.name) } }
    val groups = listOf(
        "Geräte" to devs.map { Triple(it.name, it.id, "") },
        "Betriebssysteme" to hosts.filter { calc.sw(it).type == "os" }.map { Triple(calc.label(it), "", it.id) },
        "Andere Software" to if (f.allTargets) hosts.filter { calc.sw(it).type != "os" }.map { Triple(calc.label(it), "", it.id) } else emptyList(),
    ).map { (t, l) -> t to l.filter { it.first.contains(q.trim(), true) } }.filter { it.second.isNotEmpty() }
    Row(Modifier.padding(24.dp, 0.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Wo läuft sie?", Modifier.weight(1f).semantics { heading() }, style = ty.headlineSmall); Button(close) { Text("Fertig") }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
        SearchField(q, "Ziele filtern …", Modifier.padding(bottom = 8.dp)) { q = it }
        SwitchRow("Auch Apps als Ziel anzeigen", f.allTargets, sub = "z. B. den Browser für eine Extension") { f.allTargets = it }
    }
    LazyColumn(Modifier.fillMaxHeight(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)) {
        groups.forEach { (t, l) ->
            item("h$t") { Header(t) }
            itemsIndexed(l, { _, x -> x.second + "/" + x.third }) { i, (label, dev, host) ->
                val n = f.count(dev, host)
                Seg(i == 0, i == l.lastIndex, { f.add(dev, host) }, minHeight = 52.dp) {
                    Text(label, Modifier.weight(1f))
                    if (n > 0) Badge(containerColor = cs.primary, contentColor = cs.onPrimary, modifier = Modifier.semantics { contentDescription = "$n Installationen" }) { Text("$n") }
                    Icn(if (n > 0) "check" else "add", tint = cs.primary)
                }
            }
            item("g$t") { Gap(12.dp) }
        }
        if (groups.isEmpty()) item("none") { Seg(true, true) { Small("Keine Ziele vorhanden.") } }
    }
}
