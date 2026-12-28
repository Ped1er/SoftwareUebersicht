package de.local.softwareuebersicht.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.local.softwareuebersicht.core.*

val cs @Composable get() = MaterialTheme.colorScheme
val ty @Composable get() = MaterialTheme.typography
val xc @Composable get() = LocalExtra.current
val bigFont @Composable get() = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f

val TYPE_ICONS = mapOf("app" to "apps", "ext" to "ext", "script" to "code", "os" to "mem", "de" to "desk", "other" to "dots")

@Composable
fun Icn(name: String, desc: String? = null, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = LocalContentColor.current) =
    Icon(Ic[name], desc, modifier.size(size), tint)

@Composable
fun IconBtn(name: String, desc: String, tint: Color = cs.onSurfaceVariant, onClick: () -> Unit) =
    IconButton(onClick) { Icn(name, desc, tint = tint) }

/** Form eines Listensegments: außen große, innen kleine Radien. */
fun segShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val t = if (first) 20.dp else 4.dp; val b = if (last) 20.dp else 4.dp
    return RoundedCornerShape(t, t, b, b)
}

@Composable
fun Seg(
    first: Boolean = false, last: Boolean = false, onClick: (() -> Unit)? = null, modifier: Modifier = Modifier,
    color: Color = xc.card, minHeight: Dp = 60.dp, content: @Composable RowScope.() -> Unit,
) {
    val shape = segShape(first, last)
    Row(
        modifier.padding(top = if (first) 0.dp else 2.dp).fillMaxWidth().clip(shape).background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = minHeight).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically, content = content,
    )
}

@Composable
fun RowScope.Texts(title: String, sub: String? = null) = Column(Modifier.weight(1f)) {
    Text(title, style = ty.bodyLarge)
    if (!sub.isNullOrEmpty()) Text(sub, style = ty.bodyMedium, color = cs.onSurfaceVariant)
}

@Composable
fun KeyVal(k: String, first: Boolean = false, last: Boolean = false, onClick: (() -> Unit)? = null, value: @Composable () -> Unit) =
    Seg(first, last, onClick, minHeight = 52.dp) {
        // passt beides nicht nebeneinander (lange Werte, große Schrift), rutscht der Wert in die nächste Zeile
        FlowRow(Modifier.weight(1f), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(k, Modifier.padding(end = 16.dp), cs.onSurfaceVariant)
            Box(contentAlignment = Alignment.CenterEnd) { value() }
        }
    }

@Composable
fun Header(title: String, action: (@Composable () -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 12.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f).semantics { heading() }, cs.primary, style = ty.titleSmall)
    action?.invoke()
}

@Composable fun Gap(h: Dp = 24.dp) = Spacer(Modifier.height(h))
@Composable fun Small(t: String, modifier: Modifier = Modifier, color: Color = cs.onSurfaceVariant, align: TextAlign? = null) = Text(t, modifier, color, style = ty.bodyMedium, textAlign = align)

/** Karte aus beliebig vielen Zeilen; jede Zeile erfährt, ob sie die erste/letzte ist. */
fun LazyListScope.card(key: String, title: String, rows: List<@Composable (Boolean, Boolean) -> Unit>, gap: Boolean = true) {
    if (rows.isEmpty()) return
    item("$key-h") { Header(title) }
    rows.forEachIndexed { i, r -> item("$key-$i") { r(i == 0, i == rows.lastIndex) } }
    if (gap) item("$key-g") { Gap() }
}

@Composable
fun Banner(text: String, modifier: Modifier = Modifier, actions: @Composable () -> Unit) = FlowRow(
    modifier.padding(bottom = 16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.primaryContainer).padding(16.dp, 10.dp, 8.dp, 10.dp),
    Arrangement.End, itemVerticalAlignment = Alignment.CenterVertically,
) {
    CompositionLocalProvider(LocalContentColor provides cs.onPrimaryContainer) {
        Text(text, Modifier.weight(1f).widthIn(min = 180.dp).padding(end = 8.dp), style = ty.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.End) { actions() }
    }
}
@Composable fun BannerBtn(label: String, onClick: () -> Unit) = TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = cs.onPrimaryContainer)) { Text(label) }

@Composable
fun Lead(icon: String, size: Dp = 40.dp) = Box(Modifier.size(size).clip(CircleShape).background(cs.primaryContainer), Alignment.Center) {
    Icn(icon, size = size * .55f, tint = cs.onPrimaryContainer)
}

/** Software als farbige Kachel mit Anfangsbuchstaben; ein kleines Zeichen zeigt alles, was keine App ist. */
@Composable
fun Tile(s: Sw, size: Dp = 40.dp, ring: Color = xc.card) = Box(Modifier.clearAndSetSemantics { }) {
    val k = tileColor(s.name)
    Box(Modifier.size(size).clip(RoundedCornerShape(32)).background(xc.tileBg[k]), Alignment.Center) {
        Text(initial(s.name), color = xc.tileFg[k], fontSize = (size.value * .42f).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
    if (s.type != "app") {
        val b = if (size > 60.dp) 32.dp else 20.dp
        Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(b + 4.dp).clip(CircleShape).background(ring).padding(2.dp).clip(CircleShape).background(cs.secondaryContainer), Alignment.Center) {
            Icn(TYPE_ICONS.getValue(s.type), size = b * .68f, tint = cs.onSecondaryContainer)
        }
    }
}

/** Fünf antippbare Sterne bzw. Punkte. */
@Composable
fun Stars(value: Int, field: String, onPick: (Int) -> Unit) = Row {
    val color = if (field == "imp") cs.primary else xc.star
    val name = if (field == "imp") "Wichtigkeit" else "Bewertung"
    for (n in 1..5) Box(
        Modifier.size(width = 36.dp, height = 44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { onPick(n) }
            .semantics { contentDescription = "$name $n von 5"; selected = n == value }, Alignment.Center,
    ) { Icn(if (field == "imp") "dot" else "star", size = if (field == "imp") 24.dp else 30.dp, tint = if (n <= value) color else cs.outlineVariant) }
}

@Composable
fun SearchField(value: String, hint: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    BasicTextField(
        value, onChange, modifier.fillMaxWidth().semantics { contentDescription = hint }, singleLine = true,
        textStyle = ty.bodyLarge.copy(cs.onSurface), cursorBrush = SolidColor(cs.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus() },
    ) { inner ->
        Row(Modifier.clip(RoundedCornerShape(26.dp)).background(xc.field).height(52.dp).padding(start = 16.dp, end = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Icn("search", tint = cs.onSurfaceVariant)
            Box(Modifier.weight(1f)) { if (value.isEmpty()) Text(hint, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() }
            if (value.isNotEmpty()) IconBtn("close", "Suche leeren") { onChange("") }
        }
    }
}

/** Auswahl als Chip mit Menü. */
@Composable
fun SelectChip(label: String, options: Map<String, String>, value: String, selected: Boolean, onPick: (String) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    FilterChip(selected, { open = true }, { Text(options[value].orEmpty(), Modifier.widthIn(max = 200.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        Modifier.semantics { contentDescription = "$label: ${options[value]}" }, trailingIcon = { Icn("drop", size = 18.dp) })
    DropdownMenu(open, { open = false }) {
        options.forEach { (k, v) -> DropdownMenuItem({ Text(v) }, { open = false; onPick(k) }, trailingIcon = { if (k == value) Icn("check", "ausgewählt") }) }
    }
}
@Composable
fun SortChip(value: String, onPick: (String) -> Unit) = SelectChip("Sortieren", SORTS, value, false, onPick)

@Composable
fun ToggleChip(label: String, on: Boolean, onClick: () -> Unit) =
    FilterChip(on, onClick, { Text(label) }, leadingIcon = if (on) ({ Icn("check", size = 18.dp) }) else null)

@Composable
fun TonalBtn(label: String, icon: String = "add", onClick: () -> Unit) = FilledTonalButton(onClick, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
    Icn(icon, size = 18.dp); Spacer(Modifier.width(8.dp)); Text(label)
}

@Composable
fun SwitchRow(label: String, on: Boolean, first: Boolean = true, last: Boolean = true, sub: String? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.padding(top = if (first) 0.dp else 2.dp).fillMaxWidth().clip(segShape(first, last)).background(xc.card)
        .toggle(on, onChange).heightIn(min = 60.dp).padding(16.dp, 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    Texts(label, sub)
    Switch(on, null, thumbContent = if (on) ({ Icn("check", size = SwitchDefaults.IconSize) }) else null)
}
private fun Modifier.toggle(on: Boolean, f: (Boolean) -> Unit) = clickable(role = Role.Switch) { f(!on) }.semantics { toggleableState = androidx.compose.ui.state.ToggleableState(on) }

/** Leitet einen Tipp auf ein schreibgeschütztes Textfeld weiter. */
@Composable
fun tapSource(onTap: () -> Unit): MutableInteractionSource {
    val src = remember { MutableInteractionSource() }; val f by rememberUpdatedState(onTap)
    LaunchedEffect(src) { src.interactions.collect { if (it is PressInteraction.Release) f() } }
    return src
}
