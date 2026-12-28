package de.local.softwareuebersicht.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Collator
import java.text.Normalizer
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import kotlin.math.floor

data class Device(
    val id: String, val name: String, val maker: String = "", val type: String = "", val since: String = "",
    val price: Double = 0.0, val c: String = "EUR", val note: String = "", val unused: Boolean = false,
)

/** Software gibt es nur einmal; wo sie läuft, steht ausschließlich in [Inst]. */
data class Sw(
    val id: String, val name: String, val type: String = "app", val since: String = "",
    val foss: Boolean = false, val free: Boolean = false, val murl: String = "", val durl: String = "",
    val rating: Int = 0, val imp: Int = 0, val note: String = "", val unused: Boolean = false,
)

/** Installation: genau eines von [dev] (Gerät) und [host] (andere Installation) ist gesetzt. */
data class Inst(val id: String, val sid: String, val dev: String = "", val host: String = "", val name: String = "")

/** Ausgabe: [k] once|sub|don, [r] once|m|y, [e] Ende oder leer. */
data class Exp(
    val id: String, val sid: String, val k: String, val a: Double, val c: String,
    val d: String, val r: String, val e: String = "",
)

data class Data(
    val devices: List<Device> = emptyList(), val software: List<Sw> = emptyList(),
    val installs: List<Inst> = emptyList(), val expenses: List<Exp> = emptyList(),
) {
    val isEmpty get() = devices.isEmpty() && software.isEmpty()
}

class DataError(message: String) : Exception(message)

val TYPES = linkedMapOf(
    "app" to "App", "ext" to "Extension", "script" to "Skript", "os" to "Betriebssystem",
    "de" to "Desktop-Umgebung", "other" to "Sonstige",
)
val KINDS = linkedMapOf("once" to "Einmalkauf", "sub" to "Abo", "don" to "Spende")
val REPEATS = linkedMapOf("once" to "einmalig", "m" to "monatlich", "y" to "jährlich")
val CURRENCIES = linkedMapOf("EUR" to "€ Euro", "USD" to "$ US-Dollar")
val TYPE_ORDER = listOf("os", "de", "app", "script", "ext", "other")

/** In Tests austauschbar, damit Ergebnisse mit dem Original vergleichbar sind. */
object Env {
    var uid: () -> String = { java.util.UUID.randomUUID().toString().replace("-", "").take(12) }
    var compare: Comparator<String> = run {
        val c = Collator.getInstance(Locale.GERMAN)
        Comparator { a, b -> c.compare(a, b) }
    }
}

fun todayIso(): String = LocalDate.now().toString()

private val ISO_RE = Regex("""\d{4}-\d{2}-\d{2}""")
fun isIso(v: String) = ISO_RE.matches(v) && runCatching { LocalDate.parse(v) }.isSuccess

/** Datum + n Einheiten; Monatsenden werden begrenzt (31.01. + 1 Monat = 28./29.02.). */
fun addDate(d: String, n: Int, unit: String): String {
    val x = LocalDate.parse(d)
    return when (unit) {
        "d" -> x.plusDays(n.toLong())
        "y" -> x.plusYears(n.toLong())
        else -> x.plusMonths(n.toLong())
    }.toString()
}

fun daysBetween(from: String, to: String) = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)).toInt()
fun deDate(d: String) = if (d.isEmpty()) "" else d.split("-").reversed().joinToString(".")

private val moneyFormats = HashMap<String, NumberFormat>()
@Synchronized
fun money(v: Double, c: String): String = moneyFormats.getOrPut(c) {
    NumberFormat.getCurrencyInstance(Locale.GERMANY).apply {
        currency = Currency.getInstance(c); roundingMode = RoundingMode.HALF_UP
        minimumFractionDigits = 2; maximumFractionDigits = 2
    }
}.format(v)

fun moneyMap(o: Map<String, Double>, sep: String = " · ", factor: Double = 1.0): String =
    o.filterValues { it != 0.0 }.entries.joinToString(sep) { money(it.value * factor, it.key) }.ifEmpty { "–" }

/** Zahl als Text wie in JavaScript: 1859 statt 1859.0, 4.99 bleibt 4.99. */
fun numText(v: Double): String =
    if (!v.isFinite()) v.toString() else if (v == floor(v) && v < 1e15) v.toLong().toString() else BigDecimal(v.toString()).stripTrailingZeros().toPlainString()

/** Vergleichsform eines Namens: „Proton VPN“ = „ProtonVPN“. */
fun norm(t: String): String =
    Normalizer.normalize(t.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(Regex("""[^\p{L}\p{N}]+"""), "")
        .ifEmpty { t.trim().lowercase(Locale.ROOT) }

fun webUrl(v: String): String {
    val t = v.trim()
    if (t.isEmpty()) return ""
    val m = Regex("^https?(?=://)", RegexOption.IGNORE_CASE).find(t) ?: return "https://$t"
    return m.value.lowercase() + t.substring(m.range.last + 1)
}

fun isUrl(v: String): Boolean =
    Regex("""^https?://[^\s/?#]+([/?#]\S*)?$""").matches(v) &&
        runCatching { !java.net.URL(v).host.isNullOrEmpty() }.getOrDefault(false)

/** Betrag aus einer Eingabe: „4,99“, „4.99“, „1.859“ und „1.859,50“. Leer = 0, ungültig = null. */
fun parseAmount(v: String): Double? {
    var t = v.trim().removeSuffix("€").removeSuffix("$").replace(Regex("""[\s\u00a0]"""), "")
    if (t.isEmpty()) return 0.0
    t = when {
        ',' in t -> if (Regex("""(\d+|\d{1,3}(\.\d{3})+)?,\d*""").matches(t)) t.replace(".", "").replace(',', '.') else return null
        Regex("""[1-9]\d{0,2}(\.\d{3})+""").matches(t) -> t.replace(".", "")
        else -> t
    }
    return if (Regex("""\d+\.?\d*|\.\d+""").matches(t)) t.toDoubleOrNull()?.takeIf { it < 1e12 } else null
}

fun allowed(foss: Boolean, free: Boolean): List<String> = when {
    free -> if (foss) listOf("don") else emptyList()
    foss -> listOf("once", "sub", "don")
    else -> listOf("once", "sub")
}
fun allowed(s: Sw) = allowed(s.foss, s.free)

/** Setzt das Ende auf heute (nie vor Beginn), falls die Zahlung noch läuft. */
fun cap(x: Exp, today: String) = if (x.e.isEmpty() || x.e > today) x.copy(e = maxOf(today, x.d)) else x
