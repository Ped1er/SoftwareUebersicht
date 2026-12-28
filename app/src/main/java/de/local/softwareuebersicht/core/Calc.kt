package de.local.softwareuebersicht.core

import java.text.Normalizer
import java.util.Locale
import kotlin.math.floor

data class Pay(val d: String, val a: Double, val c: String, val k: String)
data class Upcoming(val s: Sw, val x: Exp, val d: String)
data class Idea(val last: String, val apps: List<Sw>)
typealias Series = Map<String, List<Pair<String, Double>>>

/** Alle Auswertungen zu einem unveränderlichen Datenstand an einem bestimmten Tag. */
class Calc(val data: Data, val today: String) {
    private val devById = data.devices.associateBy { it.id }
    private val swById = data.software.associateBy { it.id }
    private val instById = data.installs.associateBy { it.id }
    private val expBySw = data.expenses.groupBy { it.sid }
    private val instBySw = data.installs.groupBy { it.sid }
    private val instByHost = data.installs.filter { it.host.isNotEmpty() }.groupBy { it.host }
    private val byNorm = data.software.groupBy { norm(it.name) }

    fun dev(id: String) = devById[id]
    fun sw(id: String) = swById[id]
    fun inst(id: String) = instById[id]
    fun sw(i: Inst): Sw = swById.getValue(i.sid)
    fun exps(s: Sw) = expBySw[s.id].orEmpty()
    fun installsOf(s: Sw) = instBySw[s.id].orEmpty()
    fun kidsOf(i: Inst) = instByHost[i.id].orEmpty()
    fun dups(name: String, id: String?) = byNorm[norm(name)].orEmpty().filter { it.id != id }

    // ---- Installationen ----
    private val roots = HashMap<String, String>()
    fun rootDev(i: Inst): String = roots.getOrPut(i.id) {
        var x: Inst? = i
        var n = 0
        while (x != null && n++ < 60) { if (x.dev.isNotEmpty()) return@getOrPut x.dev; x = instById[x.host] }
        ""
    }
    fun devName(id: String) = devById[id]?.name ?: "?"
    fun iname(i: Inst) = (swById[i.sid]?.name ?: "?") + if (i.name.isNotEmpty()) " · " + i.name else ""
    private fun chain(i: Inst): List<String> {
        val r = ArrayList<String>()
        var h = instById[i.host]
        while (h != null && r.size < 60) { r += iname(h); h = instById[h.host] }
        return r
    }

    /** „Spotify · Handy“; nur wenn das mehrdeutig ist, kommt dazu, worunter es läuft. */
    private val labels: Map<String, String> by lazy {
        val v = data.installs.map { k ->
            val c = chain(k); val d = devName(rootDev(k))
            listOf(emptyList(), c.take(1), c).map { (listOf(iname(k)) + it + d).joinToString(" · ") }
        }
        val counts = (0..2).map { n -> v.groupingBy { it[n] }.eachCount() }
        data.installs.indices.associate { j ->
            data.installs[j].id to (v[j].filterIndexed { n, l -> counts[n][l] == 1 }.firstOrNull() ?: v[j][2])
        }
    }
    fun label(i: Inst) = labels[i.id] ?: (iname(i) + " · " + devName(rootDev(i)))
    fun place(i: Inst) = (if (i.name.isNotEmpty()) i.name + " · " else "") +
        if (i.dev.isNotEmpty()) devName(i.dev) else instById[i.host]?.let(::label) ?: "?"
    fun under(i: Inst) = instById[i.host]?.let { "unter " + iname(it) } ?: ""

    private val up: Map<String, Set<String>> by lazy {
        data.installs.filter { it.host.isNotEmpty() }.groupBy({ it.sid }, { instById[it.host]?.sid }).mapValues { it.value.filterNotNull().toSet() }
    }
    private val down: Map<String, Set<String>> by lazy {
        up.flatMap { (s, hs) -> hs.map { it to s } }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
    }
    private fun reach(s: Sw, g: Map<String, Set<String>>): Set<String> {
        val seen = hashSetOf(s.id); val todo = ArrayDeque(listOf(s.id))
        while (todo.isNotEmpty()) g[todo.removeFirst()].orEmpty().forEach { if (seen.add(it)) todo += it }
        return seen - s.id
    }
    /** IDs aller (auch indirekt) unter- bzw. übergeordneten Software. */
    fun desc(s: Sw) = reach(s, down)
    fun ancs(s: Sw) = reach(s, up)

    private val pres: Map<String, Set<String>> by lazy {
        instBySw.mapValues { (_, l) -> l.map(::rootDev).filter { it.isNotEmpty() }.toSet() }
    }
    fun presence(s: Sw) = pres[s.id].orEmpty()
    fun where(s: Sw): String {
        val p = presence(s); val n = data.devices.filter { it.id in p }.map { it.name }
        return if (n.size > 2) "${n.size} Geräte" else n.joinToString(", ")
    }
    fun allOn(d: Device) = data.installs.filter { rootDev(it) == d.id }
    fun directOn(d: Device) = data.installs.filter { it.dev == d.id }
    val unassigned by lazy { data.software.filter { !it.unused && installsOf(it).isEmpty() } }

    // ---- Zahlungen ----
    private val paysCache = HashMap<String, List<Pay>>()
    fun pays(s: Sw): List<Pay> = paysCache.getOrPut(s.id) {
        val r = ArrayList<Pay>()
        fun add(x: Exp, d: String) { if (d <= today) r += Pay(d, x.a, x.c, x.k) }
        exps(s).filter { it.k != "sub" }.forEach { x ->
            if (x.k == "once" || x.r == "once") add(x, x.d)
            else {
                var i = 0; var d = x.d
                while (d <= today && (i == 0 || x.e.isEmpty() || d < x.e)) { add(x, d); d = addDate(x.d, ++i, x.r) }
            }
        }
        val l = subs(s)
        l.forEachIndexed { i, x ->
            val end = endOf(l, i)
            var j = 0; var d = x.d
            while (d <= today && (j == 0 || d < end)) { add(x, d); d = addDate(x.d, ++j, if (x.r == "y") "y" else "m") }
        }
        r
    }
    private fun endOf(l: List<Exp>, i: Int) =
        listOfNotNull(l[i].e.ifEmpty { null }, l.getOrNull(i + 1)?.d).minOrNull() ?: addDate(today, 1, "d")

    private val costs = HashMap<String, Map<String, Double>>()
    fun cost(s: Sw): Map<String, Double> = costs.getOrPut(s.id) { sum(pays(s)) }
    private fun sum(l: List<Pay>) = LinkedHashMap<String, Double>().apply { l.forEach { merge(it.c, it.a, Double::plus) } }
    fun cost(s: Sw, c: String) = cost(s)[c] ?: 0.0

    fun subs(s: Sw) = exps(s).filter { it.k == "sub" }.sortedBy { it.d }
    /** Aktueller Abo-Eintrag = letzter, der schon begonnen hat; spätere sind geplante Änderungen. */
    fun current(s: Sw) = subs(s).lastOrNull { it.d <= today }
    fun planned(s: Sw) = subs(s).firstOrNull { it.d > today }
    fun isOn(s: Sw): Boolean { val l = current(s) ?: return false; return !s.unused && (l.e.isEmpty() || l.e > today) }
    fun recurring(s: Sw) = exps(s).filter { it.k == "don" && it.r != "once" && (it.e.isEmpty() || it.e > today) }
    fun monthly(x: Exp) = if (x.r == "y") x.a / 12 else x.a

    private fun nextDate(x: Exp, limit: String?): String {
        var d = x.d
        for (j in 1..2400) {
            if (x.e.isNotEmpty() && d >= x.e || limit != null && d >= limit) return ""
            if (d >= today) return d
            d = addDate(x.d, j, if (x.r == "y") "y" else "m")
        }
        return ""
    }
    fun nextSub(s: Sw): Upcoming? {
        if (s.unused) return null
        val l = subs(s)
        return l.mapIndexed { i, x -> Upcoming(s, x, nextDate(x, l.getOrNull(i + 1)?.d)) }.filter { it.d.isNotEmpty() }.minByOrNull { it.d }
    }
    val upcoming: List<Upcoming> by lazy {
        data.software.filter { !it.unused }.flatMap { s -> listOfNotNull(nextSub(s)) + recurring(s).map { Upcoming(s, it, nextDate(it, null)) } }
            .filter { it.d.isNotEmpty() }.sortedBy { it.d }
    }
    /** Fällige Erinnerungen an Jahreszahlungen mit Stufe: 14 = in höchstens 14 Tagen, 1 = morgen oder heute. */
    fun reminders(): List<Pair<Upcoming, Int>> = upcoming.filter { it.x.r == "y" }.mapNotNull { u ->
        when (daysBetween(today, u.d)) { in 0..1 -> u to 1; in 2..14 -> u to 14; else -> null }
    }
    fun rel(d: String) = when (val n = daysBetween(today, d)) {
        in Int.MIN_VALUE..0 -> "heute"; 1 -> "morgen"; in 2..60 -> "in $n Tagen"; else -> ""
    }

    val active by lazy { data.software.filter(::isOn) }
    val perMonth: Map<String, Double> by lazy {
        LinkedHashMap<String, Double>().apply { active.forEach { val l = current(it)!!; merge(l.c, monthly(l), Double::plus) } }
    }
    fun total(c: String) = data.devices.filter { it.c == c }.sumOf { it.price } + data.software.sumOf { cost(it, c) }
    fun donated(c: String) = data.software.sumOf { s -> pays(s).filter { it.k == "don" && it.c == c }.sumOf { it.a } }
    fun yearly(c: String): Map<Int, Double> {
        val m = java.util.TreeMap<Int, Double>()
        data.devices.filter { it.c == c && it.price > 0 && it.since.isNotEmpty() }.forEach { m.merge(it.since.take(4).toInt(), it.price, Double::plus) }
        data.software.forEach { s -> pays(s).filter { it.c == c }.forEach { m.merge(it.d.take(4).toInt(), it.a, Double::plus) } }
        return m
    }
    /** Volle Nutzungsmonate seit „benutzt seit“ (gerundet). */
    fun months(s: Sw) = if (s.since.isEmpty()) 0 else floor(daysBetween(s.since, today) * 86400000.0 / 2629800000.0 + .5).toInt()

    /** Abokosten je Monat (Jahresabos als Monatsanteil); Pausen sind 0. */
    fun subSeries(s: Sw): Series {
        val l = subs(s).filter { it.d <= today }
        val now = today.take(7); val m = java.util.TreeMap<String, Exp>()
        fun nx(k: String) = addDate("$k-01", 1, "m").take(7)
        l.forEachIndexed { i, x ->
            val end = endOf(l, i); var k = x.d.take(7)
            while ("$k-01" < end && k <= now) { m[k] = x; k = nx(k) }
        }
        val r = LinkedHashMap<String, List<Pair<String, Double>>>()
        CURRENCIES.keys.forEach { c ->
            val own = m.filterValues { it.c == c }.keys.toList()
            if (own.isEmpty()) return@forEach
            val p = ArrayList<Pair<String, Double>>(); var k = own.first()
            while (k <= own.last()) { p += "$k-01" to (m[k]?.takeIf { it.c == c }?.let(::monthly) ?: 0.0); k = nx(k) }
            p += (if (isOn(s) && l.last().c == c) today else nx(own.last()) + "-01") to p.last().second
            r[c] = p
        }
        return r
    }
    fun donSeries(s: Sw): Series {
        val r = LinkedHashMap<String, MutableList<Pair<String, Double>>>()
        pays(s).filter { it.k == "don" }.sortedBy { it.d }.forEach { p ->
            val l = r.getOrPut(p.c) { ArrayList() }; l += p.d to (l.lastOrNull()?.second ?: 0.0) + p.a
        }
        r.values.forEach { it += today to it.last().second }
        return r
    }

    // ---- Listen ----
    fun comparator(sort: String): Comparator<Sw> {
        val nm = Comparator<Sw> { a, b -> Env.compare.compare(a.name, b.name) }
        return when (sort) {
            "abc" -> nm
            "rat" -> compareByDescending<Sw> { it.rating }.then(nm)
            "eur" -> compareByDescending<Sw> { cost(it, "EUR") }.then(nm)
            "usd" -> compareByDescending<Sw> { cost(it, "USD") }.then(nm)
            else -> compareByDescending<Sw> { it.imp }.then(nm)
        }
    }
    fun sortInstalls(l: List<Inst>, sort: String): List<Inst> {
        val c = comparator(sort)
        return l.sortedWith { a, b -> c.compare(sw(a), sw(b)).takeIf { it != 0 } ?: Env.compare.compare(a.name, b.name) }
    }
    val byTypeThenName = Comparator<Sw> { a, b ->
        (TYPE_ORDER.indexOf(a.type) - TYPE_ORDER.indexOf(b.type)).takeIf { it != 0 } ?: Env.compare.compare(a.name, b.name)
    }
    val hostOrder = Comparator<Inst> { a, b ->
        (TYPE_ORDER.indexOf(sw(a).type) - TYPE_ORDER.indexOf(sw(b).type)).takeIf { it != 0 } ?: Env.compare.compare(label(a), label(b))
    }

    /** Offene Punkte: Statistik-Karte „Noch offen“ und Filter im Software-Tab. */
    fun check(key: String, s: Sw) = when (key) {
        "dup" -> dups(s.name, s.id).isNotEmpty()
        "cost" -> !s.free && !s.unused && exps(s).isEmpty()
        "rate" -> !s.unused && s.rating == 0 && s.imp == 0
        else -> !s.unused && s.murl.isEmpty()
    }
    fun toRate() = data.software.filter { check("rate", it) }
        .sortedWith(compareByDescending<Sw> { presence(it).size }.then(comparator("abc")))

    /** Open Source, die hoch bewertet ist und seit einem Jahr nichts bekommen hat; gleicher Spendenlink zählt zusammen. */
    val ideas: List<Idea> by lazy {
        fun v(s: Sw) = s.rating + s.imp
        val y = addDate(today, -1, "y")
        val byVal = compareByDescending<Sw> { v(it) }
        data.software.filter { it.foss && it.durl.isNotEmpty() }.groupBy { s ->
            s.durl.replace(Regex("""^https?://(www\.)?"""), "").replace(Regex("[?#].*$"), "").removeSuffix("/").lowercase(Locale.ROOT) +
                (Regex("""hosted_button_id=\w+""").find(s.durl)?.value ?: "")
        }.values.mapNotNull { g ->
            val p = g.flatMap { s -> pays(s).filter { it.k == "don" }.map { it.d } }.maxOrNull() ?: ""
            val a = g.filter { !it.unused }.sortedWith(byVal.then(byTypeThenName))
            if (a.isEmpty() || g.any { recurring(it).isNotEmpty() } || p >= y || v(a[0]) < 8) null else Idea(p, a)
        }.sortedWith(compareByDescending<Idea> { v(it.apps[0]) }.thenByDescending { it.apps.size }.thenComparing({ it.apps[0] }, comparator("abc")))
    }
}

val CHECKS = linkedMapOf(
    "dup" to "Gleicher Name wie ein anderer Eintrag", "cost" to "Kostenpflichtig, aber ohne Ausgabe",
    "rate" to "Noch nicht bewertet", "web" to "Ohne Herstellerwebseite",
)
val SORTS = linkedMapOf("imp" to "Wichtigkeit", "abc" to "Alphabet", "rat" to "Bewertung", "eur" to "Kosten €", "usd" to "Kosten $")

fun initial(name: String): String {
    var i = 0
    while (i < name.length) {
        val cp = name.codePointAt(i)
        if (Character.isLetterOrDigit(cp)) return String(Character.toChars(cp)).uppercase(Locale.GERMAN)
        i += Character.charCount(cp)
    }
    return "?"
}

/** Zwischenüberschrift in langen Listen, passend zur Sortierung. */
fun groupTitle(s: Sw, sort: String): String? = when (sort) {
    "abc" -> Normalizer.normalize(initial(s.name), Normalizer.Form.NFD).take(1).let { if (it[0].isLetter()) it else "0–9" }
    "imp" -> if (s.imp > 0) "Wichtigkeit ${s.imp} von 5" else "Ohne Wichtigkeit"
    "rat" -> if (s.rating > 0) "Bewertung ${s.rating} von 5" else "Ohne Bewertung"
    else -> null
}
fun tileColor(name: String): Int { var h = 0; name.codePoints().forEach { h = (h * 31 + it) % 9973 }; return h % 12 }

fun deviceIcon(type: String, name: String): String {
    val t = "$type $name".lowercase(Locale.GERMAN)
    return listOf(
        "tablet" to "tablet|ipad", "phone" to "phone|handy|pixel", "watch" to """watch|\buhr""", "tv" to """\btv\b|fernseh""",
        "server" to """server|\bnas\b|router|raspberry""", "laptop" to "laptop|notebook|macbook",
        "game" to "konsole|xbox|playstation|switch|steam deck", "desk" to """\bpc\b|desktop|rechner|computer|imac""",
    ).firstOrNull { Regex(it.second).containsMatchIn(t) }?.first ?: "devices"
}
