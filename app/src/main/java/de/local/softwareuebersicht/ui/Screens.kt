package de.local.softwareuebersicht.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.local.softwareuebersicht.*
import de.local.softwareuebersicht.core.*

/** Rahmen aller Seiten: Kopfleiste, Liste (max. 720 dp), Navigationsleiste bzw. Knopf unten rechts. */
@Composable
private fun Page(
    st: AppState, entry: Entry, title: String, onEdit: (() -> Unit)? = null, fab: Pair<String, () -> Unit>? = null,
    pinned: (@Composable () -> Unit)? = null, list: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit,
) {
    val detail = !entry.isTab
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 420 } }
    var expanded by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        var last = 0L
        snapshotFlow { list.firstVisibleItemIndex * 100000L + list.firstVisibleItemScrollOffset }.collect {
            if (it < 40) expanded = true else if (it > last + 8) expanded = false else if (it < last - 8) expanded = true
            last = it
        }
    }
    Scaffold(
        topBar = {
            Column(Modifier.background(cs.background).statusBarsPadding().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                Row(Modifier.fillMaxWidth().height(64.dp).padding(start = if (detail) 8.dp else 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (detail) FilledTonalIconButton(st::back, colors = IconButtonDefaults.filledTonalIconButtonColors(xc.field, cs.onSurface)) { Icn("back", "Zurück") }
                    Box(Modifier.weight(1f).padding(horizontal = if (detail) 12.dp else 0.dp)) {
                        if (!detail) Text(title, Modifier.semantics { heading() }, fontSize = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = ty.headlineSmall)
                        else androidx.compose.animation.AnimatedVisibility(scrolled, enter = fadeIn(), exit = fadeOut()) { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = ty.titleLarge) }
                    }
                    if (onEdit != null) IconBtn("edit", "Bearbeiten", onClick = onEdit)
                    IconBtn("more", "Einstellungen und Daten") { st.openSheet(Sheet.Settings) }
                }
                pinned?.let { Box(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp).align(Alignment.CenterHorizontally)) { it() } }
            }
        },
        bottomBar = { if (!detail) NavBar(st, entry.route) },
        floatingActionButton = {
            fab?.let { (l, f) ->
                ExtendedFloatingActionButton({ Text(l) }, { Icn("add", "$l hinzufügen") }, f, expanded = expanded,
                    containerColor = cs.primaryContainer, contentColor = cs.onPrimaryContainer)
            }
        },
        snackbarHost = { SnackbarHost(st.snackbar) { Snackbar(it, Modifier.clickable { it.dismiss() }) } },
        containerColor = cs.background, contentWindowInsets = WindowInsets.safeDrawing,
    ) { pad ->
        val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
        Box(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()), Alignment.TopCenter) {
            LazyColumn(
                Modifier.widthIn(max = 752.dp).fillMaxHeight(), list,
                PaddingValues(16.dp + pad.calculateLeftPadding(dir), 4.dp, 16.dp + pad.calculateRightPadding(dir), pad.calculateBottomPadding() + if (fab != null) 88.dp else 24.dp),
                content = content,
            )
            // Bei 3-Tasten-Navigation bleiben die Tasten vor durchscrollendem Inhalt lesbar
            if (detail) Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.tappableElement).background(cs.background.copy(alpha = .9f)))
        }
    }
}

@Composable
private fun NavBar(st: AppState, route: String) = NavigationBar(containerColor = cs.surfaceContainer) {
    listOf(Triple("/", "home", "Übersicht"), Triple("/sw", "apps", "Software"), Triple("/st", "chart", "Statistik")).forEach { (r, i, l) ->
        NavigationBarItem(route == r, { st.tab(r) }, { Icn(if (i == "home" && route != r) "homeO" else i) }, label = { Text(l) })
    }
}

/** Kopf der Detailseiten, wie bei „App-Info“. */
@Composable
private fun Hero(title: String, sub: String, lead: @Composable () -> Unit, chips: (@Composable () -> Unit)? = null) =
    Column(Modifier.fillMaxWidth().padding(8.dp, 4.dp, 8.dp, 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        lead()
        Text(title, Modifier.padding(top = 16.dp).semantics { heading() }, style = ty.headlineMedium, textAlign = TextAlign.Center)
        if (sub.isNotEmpty()) Text(sub, Modifier.padding(top = 4.dp), cs.onSurfaceVariant, textAlign = TextAlign.Center)
        chips?.let { FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { it() } }
    }
@Composable
private fun Tag(t: String) = Text(t, Modifier.clip(RoundedCornerShape(8.dp)).background(xc.field).padding(12.dp, 6.dp), style = ty.labelLarge)

@Composable
private fun UnusedBanner(st: AppState, o: Any) = Banner("Nicht mehr genutzt") {
    BannerBtn("Wiederherstellen") { st.restore(o) }
    BannerBtn("Löschen") { st.kill(o) }
}

// ---- Softwarelisten ----
private class Item(val s: Sw, val i: Inst?, val extra: String)

@Composable
private fun SwRow(st: AppState, r: Item, first: Boolean, last: Boolean, grouped: Boolean, modifier: Modifier = Modifier) {
    val s = r.s
    val sub = listOf(
        if (s.type == "app") "" else TYPES.getValue(s.type), if (s.unused) "nicht mehr genutzt" else "", r.extra,
        moneyMap(st.calc.cost(s)).let { if (it == "–") "" else it }, if (!grouped && st.sort == "imp" && s.imp > 0) "Wichtigkeit ${s.imp}/5" else "",
    ).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { TYPES.getValue(s.type) }
    Seg(first, last, { st.go(if (r.i != null) "/i/${r.i.id}" else "/s/${s.id}") }, modifier) {
        Tile(s)
        Texts(s.name + if (r.i != null && r.i.name.isNotEmpty()) " · " + r.i.name else "", sub)
        if (s.rating > 0) Row(Modifier.semantics(true) { contentDescription = "Bewertung ${s.rating} von 5" }, verticalAlignment = Alignment.CenterVertically) {
            Icn("star", size = 18.dp, tint = xc.star); Text("${s.rating}", Modifier.clearAndSetSemantics { }, cs.onSurfaceVariant, style = ty.bodyMedium)
        }
    }
}

/** Sortierte Liste mit Zwischenüberschriften und (ab 11 Einträgen) eigener Suche. */
private fun LazyListScope.swList(
    st: AppState, key: String, title: String, all: List<Item>, query: String = "", onQuery: ((String) -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    item("$key-h") { Header(title) { if (all.size > 1) SortChip(st.sort) { st.sort = it } } }
    if (onQuery != null && all.size > 10) item("$key-q") { SearchField(query, "In dieser Liste suchen", Modifier.padding(bottom = 8.dp), onQuery) }
    val q = if (onQuery != null && all.size > 10) query.trim() else ""
    val l = if (q.isEmpty()) all else all.filter { r ->
        listOf(r.s.name, r.i?.name.orEmpty(), TYPES.getValue(r.s.type), r.extra).any { it.contains(q, true) }
    }
    val groups = if (q.isEmpty() && all.size > 10) l.map { groupTitle(it.s, st.sort) } else emptyList()
    val grouped = groups.distinct().size > 1
    l.forEachIndexed { k, r ->
        val start = grouped && (k == 0 || groups[k] != groups[k - 1]); val end = grouped && (k == l.lastIndex || groups[k] != groups[k + 1])
        if (start) item("$key-t$k", "t") { Text(groups[k]!!, Modifier.padding(12.dp, if (k == 0) 4.dp else 16.dp, 12.dp, 6.dp), cs.onSurfaceVariant, style = ty.titleSmall) }
        item("$key-row-${r.i?.id ?: r.s.id}", "sw") { SwRow(st, r, k == 0 || start, k == l.lastIndex || end, grouped) }
    }
    if (l.isEmpty() && (q.isNotEmpty() || actions == null)) item("$key-n") { Seg(true, true) { Small(if (q.isNotEmpty()) "Keine Treffer" else "Keine Software") } }
    if (actions != null) item("$key-a") { FlowRow(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) { actions() } }
    item("$key-g") { Gap() }
}
private fun AppState.sorted(l: List<Sw>) = l.sortedWith(calc.comparator(sort))

// ---- Kreisdiagramme ----
private fun AppState.costs(ds: List<Device>, ss: List<Sw>) = listOf("EUR", "USD").associateWith { c ->
    (ds.filter { it.c == c }.map { CostItem(it.name, it.price, "/d/${it.id}") } + ss.map { CostItem(it.name, calc.cost(it, c), "/s/${it.id}") })
        .filter { it.v > 0 }.sortedByDescending { it.v }
}.filterValues { it.isNotEmpty() }
private fun LazyListScope.pies(st: AppState, m: Map<String, List<CostItem>>) = m.forEach { (c, l) ->
    card("pie$c", "Ausgaben in $c", listOf { _, _ -> Pie(l, c) { st.openSheet(Sheet.Costs(c, l)) } })
}

// ---- Übersicht ----
@Composable
fun HomePage(st: AppState, entry: Entry) {
    val calc = st.calc; val d = st.data
    val costs = remember(calc) { st.costs(d.devices, d.software) }
    val un = remember(calc, st.sort) { st.sorted(calc.unassigned).map { Item(it, null, "") } }
    val old = d.devices.filter { it.unused } + d.software.filter { it.unused }
    var q by rememberSaveable { mutableStateOf("") }
    val age = if (st.backupDate.isEmpty()) 999 else daysBetween(st.backupDate, calc.today)
    val nag = !d.isEmpty && (st.backupDate.isEmpty() || age > 30 && st.changedSinceBackup)
    Page(st, entry, "Übersicht", fab = "Gerät" to { st.openForm(DeviceForm(st, null)) }) {
        if (nag) item("nag") {
            Banner((if (st.backupDate.isEmpty()) "Noch keine Sicherung." else "Letzte Sicherung vor $age Tagen.") + " Die Daten liegen nur auf diesem Handy.") { BannerBtn("Sichern") { st.openSheet(Sheet.Settings) } }
        }
        if (st.autoError.isNotEmpty()) item("autoerr") { Banner(st.autoError) { BannerBtn("Prüfen") { st.openSheet(Sheet.Settings) } } }
        // Jahreszahlungen der nächsten 14 Tage, damit sich ein Abo noch rechtzeitig kündigen lässt
        calc.upcoming.filter { it.x.r == "y" && daysBetween(calc.today, it.d) < 15 }.forEach { u ->
            item("due${u.x.id}") {
                Banner("${u.s.name}: ${if (u.x.k == "don") "Spende" else "Abo"} über ${money(u.x.a, u.x.c)} wird ${calc.rel(u.d)} abgebucht (${deDate(u.d)}).") { BannerBtn("Ansehen") { st.go("/s/${u.s.id}") } }
            }
        }
        val act = d.devices.filter { !it.unused }
        card("dev", "Geräte", if (act.isEmpty()) listOf { a, b -> Seg(a, b) { Small("Noch keine Geräte – tippe unten auf „Gerät“, um das erste anzulegen. Eine vorhandene Sicherung kannst du oben rechts über ⋮ importieren.") } }
        else act.map { x -> { a, b -> Seg(a, b, { st.go("/d/${x.id}") }) { Lead(deviceIcon(x.type, x.name)); Texts(x.name); Icn("chev", tint = cs.onSurfaceVariant) } } })
        if (costs.isEmpty()) card("pie", "Ausgaben in EUR", listOf { a, b -> Seg(a, b) { Small("Noch keine Ausgaben") } }) else pies(st, costs)
        if (un.isNotEmpty()) swList(st, "un", "Nicht zugeordnete Software", un, q, { q = it }) { TonalBtn("Neue Software") { st.openForm(SoftwareForm(st, null)) } }
        card("old", "Nicht mehr genutzt", old.map { o ->
            { a, b ->
                val dev = o as? Device; val s = o as? Sw
                Seg(a, b, { st.go(if (dev != null) "/d/${dev.id}" else "/s/${s!!.id}") }) {
                    if (dev != null) Lead(deviceIcon(dev.type, dev.name)) else Tile(s!!)
                    Texts(dev?.name ?: s!!.name, if (dev != null) "Gerät" else TYPES[s!!.type])
                    Row { IconBtn("restore", "Wiederherstellen") { st.restore(o) }; IconBtn("trash", "Endgültig löschen", cs.error) { st.kill(o) } }
                }
            }
        })
    }
}

// ---- Software ----
@Composable
fun SoftwarePage(st: AppState, entry: Entry) {
    val f = st.filter; val calc = st.calc
    val hits = remember(calc, f) {
        val q = f.q.trim()
        st.data.software.filter { s ->
            (f.check.isEmpty() || calc.check(f.check, s)) && (f.type.isEmpty() || s.type == f.type) && (!f.foss || s.foss) && (!f.active || calc.isOn(s)) &&
                (!f.unused || s.unused) && (f.dev.isEmpty() || f.dev in calc.presence(s)) && (q.isEmpty() || "${s.name} ${s.note}".contains(q, true))
        }
    }
    val items = remember(hits, st.sort) {
        if (f.dev.isEmpty()) st.sorted(hits).map { Item(it, null, calc.where(it)) }
        else calc.sortInstalls(hits.flatMap { calc.installsOf(it) }.filter { calc.rootDev(it) == f.dev }, st.sort).map { Item(calc.sw(it), it, calc.under(it)) }
    }
    val list = rememberLazyListState()
    // Neuer Filter: Ergebnis von oben zeigen (nicht beim Zurückkehren auf die Seite)
    var seen by rememberSaveable { mutableStateOf(f.toString()) }
    LaunchedEffect(f) { if (seen != f.toString()) { seen = f.toString(); list.scrollToItem(0) } }
    Page(st, entry, "Software", fab = "Software" to { st.openForm(SoftwareForm(st, null)) }, list = list,
        pinned = { SearchField(f.q, "Software suchen", Modifier.padding(bottom = 4.dp)) { st.filter = f.copy(q = it) } }) {
        item("chips") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (f.check.isNotEmpty()) {
                    FilterChip(true, { st.filter = Filter() }, { Text(CHECKS.getValue(f.check)) }, trailingIcon = { Icn("close", "Filter entfernen", size = 18.dp) })
                    if (f.check == "rate") AssistChip({ st.openRate() }, { Text("Nacheinander bewerten") }, leadingIcon = { Icn("star", size = 18.dp) })
                }
                SelectChip("Typ", mapOf("" to "Alle Typen") + TYPES, f.type, f.type.isNotEmpty()) { st.filter = f.copy(type = it) }
                SelectChip("Gerät", mapOf("" to "Alle Geräte") + st.data.devices.associate { it.id to it.name }, f.dev, f.dev.isNotEmpty()) { st.filter = f.copy(dev = it) }
                ToggleChip("Open Source", f.foss) { st.filter = f.copy(foss = !f.foss) }
                ToggleChip("Abo aktiv", f.active) { st.filter = f.copy(active = !f.active) }
                ToggleChip("Nicht mehr genutzt", f.unused) { st.filter = f.copy(unused = !f.unused) }
            }
        }
        swList(st, "sw", if (hits.size == 1) "1 Eintrag" else "${hits.size} Einträge", items)
    }
}
fun AppState.openRate() { val l = calc.toRate().map { it.id }; if (l.isEmpty()) snack("Alles ist bewertet.") else openSheet(Sheet.Rate(l)) }

// ---- Statistik ----
@Composable
fun StatsPage(st: AppState, entry: Entry) {
    val calc = st.calc; val d = st.data; val open = LocalLinks.current; val big = bigFont
    val years = remember(calc) { listOf("EUR", "USD").associateWith { calc.yearly(it) }.filterValues { it.isNotEmpty() } }
    val tiles = remember(calc) {
        fun both(f: (String) -> Double) = moneyMap(mapOf("EUR" to f("EUR"), "USD" to f("USD")), "\n")
        listOf("Aktive Abos" to "${calc.active.size}", "Software / Geräte" to "${d.software.size} / ${d.devices.size}", "Abos pro Monat" to moneyMap(calc.perMonth, "\n"),
            "Abos pro Jahr" to moneyMap(calc.perMonth, "\n", 12.0), "Gesamtausgaben" to both(calc::total), "Spenden gesamt" to both(calc::donated))
    }
    val todo = remember(calc) { CHECKS.map { (k, l) -> Triple(k, l, d.software.count { calc.check(k, it) }) }.filter { it.third > 0 } }
    Page(st, entry, "Statistik") {
        item("tiles") {
            Column(Modifier.padding(bottom = 24.dp).clip(RoundedCornerShape(20.dp)), Arrangement.spacedBy(2.dp)) {
                tiles.chunked(if (big) 1 else 2).forEach { r ->
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(2.dp)) {
                        r.forEach { (k, v) -> Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(xc.card).padding(16.dp, 14.dp)) { Small(k); Text(v, style = ty.titleLarge) } }
                    }
                }
            }
        }
        if (todo.isNotEmpty()) {
            card("todo", "Noch offen", todo.map { (k, l, n) -> { a, b -> Seg(a, b, { st.showChecked(k) }) { Texts(l); Text("$n"); Icn("chev", tint = cs.onSurfaceVariant) } } }, gap = false)
            item("todo-a") { Box(Modifier.padding(top = 6.dp, bottom = 24.dp)) { if (todo.any { it.first == "rate" }) TonalBtn("Nacheinander bewerten", "star") { st.openRate() } } }
        }
        val up = calc.upcoming.take(10)
        card("up", "Anstehende Zahlungen", if (up.isEmpty()) listOf { a, b -> Seg(a, b) { Small("Keine laufenden Abos oder Dauerspenden.") } } else up.map { u ->
            { a, b ->
                Seg(a, b, { st.go("/s/${u.s.id}") }) {
                    Lead(if (u.x.k == "don") "don" else "renew")
                    Texts(u.s.name, listOf(deDate(u.d), calc.rel(u.d)).filter { it.isNotEmpty() }.joinToString(", ") + " · ${if (u.x.k == "don") "Spende" else "Abo"} ${REPEATS[u.x.r]}")
                    Text(money(u.x.a, u.x.c))
                }
            }
        })
        val ideas = calc.ideas.take(5)
        if (ideas.isNotEmpty()) {
            item("idea-h") { Header("Spendenideen"); Small("Open Source, die du hoch bewertet hast und an die in den letzten 12 Monaten keine Spende ging.", Modifier.padding(12.dp, 0.dp, 12.dp, 8.dp)) }
            itemsIndexed(ideas, { _, x -> "idea-row-${x.apps[0].id}" }) { i, x ->
                val s = x.apps[0]
                Seg(i == 0, i == ideas.lastIndex, { st.go("/s/${s.id}") }) {
                    Tile(s)
                    Texts(s.name + if (x.apps.size > 1) " + ${x.apps.size - 1} weitere" else "", (if (s.rating > 0) "★ ${s.rating} · " else "") + if (x.last.isEmpty()) "noch keine Spende" else "zuletzt ${deDate(x.last)}")
                    FilledTonalButton({ open(s.durl) }) { Text("Spenden") }
                }
            }
            item("idea-g") { Gap() }
        }
        years.forEach { (c, m) -> card("year$c", "Ausgaben pro Jahr in $c", listOf { _, _ -> Bars(m, c) }) }
        if (years.isNotEmpty()) item("foot") { Small("Geräte zählen im Jahr ihres Nutzungsbeginns („benutzt seit“).", Modifier.padding(horizontal = 12.dp)) }
    }
}

// ---- Gerät ----
@Composable
fun DevicePage(st: AppState, entry: Entry) {
    val calc = st.calc; val d = calc.dev(entry.id) ?: return
    val all = remember(calc, d) { calc.allOn(d) }; val direct = remember(calc, d) { calc.directOn(d) }
    val shown = if (st.deep) all else direct
    val items = remember(calc, shown, st.sort) { calc.sortInstalls(shown, st.sort).map { Item(calc.sw(it), it, calc.under(it)) } }
    val costs = remember(calc, shown) { st.costs(emptyList(), shown.map(calc::sw).distinct()) }
    var q by rememberSaveable { mutableStateOf("") }
    Page(st, entry, d.name, { st.openForm(DeviceForm(st, d)) }, "Software" to { st.openForm(SoftwareForm(st, null, preset = listOf(Row("", d.id, "", "")))) }) {
        item("hero") { Hero(d.name, d.type, { Lead(deviceIcon(d.type, d.name), 88.dp) }) }
        if (d.unused) item("unused") { UnusedBanner(st, d) }
        val rows = ArrayList<@Composable (Boolean, Boolean) -> Unit>()
        listOf("os" to "Betriebssystem", "de" to "Desktop-Umgebung").forEach { (t, l) ->
            val x = all.filter { calc.sw(it).type == t }
            if (x.isNotEmpty()) rows += { a, b -> KeyVal(l, a, b) { Links(x.map { calc.iname(it) to { st.go("/i/${it.id}") } }) } }
        }
        listOf("Hersteller" to d.maker, "Benutzt seit" to deDate(d.since), "Preis" to if (d.price > 0) money(d.price, d.c) else "").filter { it.second.isNotEmpty() }
            .forEach { (k, v) -> rows += { a, b -> KeyVal(k, a, b) { Text(v, textAlign = TextAlign.End) } } }
        if (d.note.isNotBlank()) rows += { a, b -> Note(d.note, a, b) }
        card("info", "Angaben", rows)
        pies(st, costs)
        item("deep") { SwitchRow("Auch untergeordnete Software anzeigen (${all.size - direct.size})", st.deep) { st.deep = it }; Gap() }
        swList(st, "on", "Software auf diesem Gerät", items, q, { q = it }) { TonalBtn("Vorhandene zuordnen") { st.assignTo(d) } }
    }
}

@Composable
private fun Links(l: List<Pair<String, () -> Unit>>) = Column(horizontalAlignment = Alignment.End) {
    l.forEach { (t, f) -> Text(t, Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = f).padding(4.dp, if (l.size > 1) 6.dp else 8.dp), cs.primary, textAlign = TextAlign.End, style = ty.titleMedium) }
}
@Composable
private fun Note(t: String, first: Boolean, last: Boolean) = Seg(first, last, minHeight = 52.dp) {
    Column(Modifier.weight(1f).padding(vertical = 4.dp)) { Text("Notiz", color = cs.onSurfaceVariant); SelectionContainer { Text(t) } }
}

// ---- Software bzw. Installation ----
@Composable
fun DetailPage(st: AppState, entry: Entry) {
    val calc = st.calc; val open = LocalLinks.current
    val ins = if (entry.kind == "i") calc.inst(entry.id) ?: return else null
    val s = if (ins != null) calc.sw(ins) else calc.sw(entry.id) ?: return
    val mine = calc.installsOf(s); val kids = if (ins != null) calc.kidsOf(ins) else mine.flatMap(calc::kidsOf)
    val items = remember(calc, kids, st.sort) { calc.sortInstalls(kids, st.sort).map { Item(calc.sw(it), it, if (ins != null) "" else calc.inst(it.host)?.let { h -> "unter " + calc.label(h) }.orEmpty()) } }
    val title = if (ins != null) calc.iname(ins) else s.name
    var q by rememberSaveable { mutableStateOf("") }
    Page(st, entry, title, { st.openForm(SoftwareForm(st, s)) }) {
        item("hero") {
            val dev = ins?.let { calc.dev(calc.rootDev(it)) }
            Hero(title, TYPES.getValue(s.type), { Tile(s, 88.dp, cs.background) }, if (dev == null && !s.foss && !s.free) null else ({
                if (dev != null) AssistChip({ st.go("/d/${dev.id}") }, { Text(dev.name) }, Modifier.height(32.dp), leadingIcon = { Icn(deviceIcon(dev.type, dev.name), size = 18.dp) })
                if (s.foss) Tag("Open Source")
                if (s.free) Tag("Kostenlos")
            }))
        }
        val dups = if (ins == null) calc.dups(s.name, s.id) else emptyList()
        if (dups.isNotEmpty()) item("dup") {
            Banner("Es gibt noch einen Eintrag mit diesem Namen: " + dups.joinToString(", ") { x -> "${x.name} (${listOf(TYPES[x.type], calc.where(x)).filter { !it.isNullOrEmpty() }.joinToString(" · ")})" }) {
                dups.forEachIndexed { n, x -> BannerBtn(if (dups.size > 1) "Ansehen (${n + 1})" else "Ansehen") { st.go("/s/${x.id}") } }; BannerBtn("Zusammenführen") { st.openMerge(s) }
            }
        }
        if (s.unused) item("unused") { UnusedBanner(st, s) }
        if (s.murl.isNotEmpty() || s.foss && s.durl.isNotEmpty()) item("links") {
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                if (s.murl.isNotEmpty()) BigLink("web", s.murl.replace(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "").replace(Regex("[/?#].*$"), ""), "Webseite öffnen") { open(s.murl) }
                if (s.foss && s.durl.isNotEmpty()) BigLink("don", "Spenden", "Spendenseite öffnen") { open(s.durl) }
            }
        }
        val rows = arrayListOf<@Composable (Boolean, Boolean) -> Unit>(
            { a, b -> KeyVal("Bewertung", a, b) { Stars(s.rating, "rating") { st.rate(s, "rating", it) } } },
            { a, b -> KeyVal("Wichtigkeit", a, b) { Stars(s.imp, "imp") { st.rate(s, "imp", it) } } },
        )
        if (s.since.isNotEmpty()) rows += { a, b -> KeyVal("Benutzt seit", a, b) { Text(deDate(s.since)) } }
        if (ins != null) rows += { a, b ->
            val h = calc.inst(ins.host)
            KeyVal("Läuft auf", a, b) { Links(listOf(if (h != null) calc.label(h) to { st.go("/i/${h.id}") } else calc.devName(ins.dev) to { st.go("/d/${ins.dev}") })) }
        }
        if (s.note.isNotBlank()) rows += { a, b -> Note(s.note, a, b) }
        card("det", "Details", rows)
        if (ins == null) card("inst", if (mine.size > 1) "Installationen (${mine.size})" else "Installation", mine.map { i ->
            { a, b ->
                val d = calc.dev(calc.rootDev(i))
                Seg(a, b, { st.go("/i/${i.id}") }) { Lead(if (d == null) "devices" else deviceIcon(d.type, d.name)); Texts(calc.place(i)); Icn("chev", tint = cs.onSurfaceVariant) }
            }
        })
        expenses(st, s, ins != null)
        if (calc.current(s) != null) card("subs", "Abokosten pro Monat", listOf { _, _ -> LineChart(calc.subSeries(s), "Verlauf der Abokosten pro Monat") })
        if (calc.exps(s).any { it.k == "don" } && calc.donSeries(s).isNotEmpty()) card("dons", "Spenden insgesamt", listOf { _, _ -> LineChart(calc.donSeries(s), "Verlauf der Spenden") })
        swList(st, "kids", "Enthaltene Software", items, q, { q = it }) {
            val target = ins ?: mine.singleOrNull()
            TonalBtn("Neue Software") { st.openForm(SoftwareForm(st, null, if (s.type == "os") "app" else "ext", listOfNotNull(target?.let { Row("", "", it.id, "") }))) }
            TonalBtn("Vorhandene zuordnen") { st.assignTo(ins ?: s) }
        }
    }
}

@Composable
private fun RowScope.BigLink(icon: String, label: String, desc: String, onClick: () -> Unit) = Column(
    Modifier.weight(1f, false).widthIn(max = 220.dp).clip(RoundedCornerShape(28.dp)).clickable(onClickLabel = desc, role = Role.Button, onClick = onClick), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
) {
    Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(cs.secondaryContainer), Alignment.Center) { Icn(icon, tint = cs.onSecondaryContainer) }
    Text(label, Modifier.padding(horizontal = 8.dp).padding(bottom = 4.dp), style = ty.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

private fun LazyListScope.expenses(st: AppState, s: Sw, single: Boolean) {
    val calc = st.calc; val rows = ArrayList<@Composable (Boolean, Boolean) -> Unit>()
    fun kv(k: String, v: String) { if (v.isNotEmpty()) rows += { a, b -> KeyVal(k, a, b) { Text(v, textAlign = TextAlign.End) } } }
    fun per(x: Exp) = "${money(x.a, x.c)} / ${if (x.r == "y") "Jahr" else "Monat"}"
    val cost = calc.cost(s); val n = calc.months(s); val l = calc.current(s); val pn = calc.planned(s)
    kv(if (single) "Gesamtkosten (alle Installationen)" else "Gesamtkosten", moneyMap(cost))
    if (n > 0 && cost.values.any { it > 0 }) kv("Ø pro Nutzungsmonat", moneyMap(cost, factor = 1.0 / n))
    if (l != null) kv("Abo", if (calc.isOn(s)) "aktiv · ${per(l)}" else "beendet" + if (l.e.isNotEmpty()) " am ${deDate(l.e)}" else "")
    if (pn != null && !s.unused) kv("Geplant", "ab ${deDate(pn.d)} · ${per(pn)}")
    calc.nextSub(s)?.let { u -> kv("Nächste Zahlung", listOf(deDate(u.d), calc.rel(u.d)).filter { it.isNotEmpty() }.joinToString(", ")) }
    calc.exps(s).sortedBy { it.d }.reversed().forEach { x ->
        rows += { a, b ->
            Seg(a, b, { st.openForm(ExpenseForm(st, s, x, x.k)) }) {
                Lead(if (x.k == "don") "don" else if (x.k == "sub") "renew" else "cart")
                Texts(KINDS.getValue(x.k) + if (x.r != "once") " · ${REPEATS[x.r]}" else "", deDate(x.d) + if (x.r != "once") " – " + if (x.e.isEmpty()) "laufend" else deDate(x.e) else "")
                Text(money(x.a, x.c))
            }
        }
    }
    val kinds = allowed(s)
    if (kinds.isEmpty()) rows += { a, b -> Seg(a, b) { Small("Kostenlose Software ohne Open Source: keine Ausgaben möglich.") } }
    card("exp", "Ausgaben", rows, gap = false)
    item("exp-a") { FlowRow(Modifier.padding(top = 6.dp, bottom = 24.dp), Arrangement.spacedBy(8.dp)) { kinds.forEach { k -> TonalBtn(KINDS.getValue(k)) { st.openForm(ExpenseForm(st, s, null, k)) } } } }
}
