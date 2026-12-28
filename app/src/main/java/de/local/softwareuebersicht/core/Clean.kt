package de.local.softwareuebersicht.core

import kotlinx.serialization.json.*
import kotlin.math.floor

data class Cleaned(val data: Data, val notes: List<String>)

private fun s(v: Any?): String = when (v) {
    null -> ""
    is Double -> numText(v)
    is List<*> -> v.joinToString(",") { s(it) }
    else -> v.toString()
}.trim()

private fun bool(v: Any?) = v == true || v == 1.0 || v == "1" || v == "true"
private fun num(v: Any?): Double = when (v) {
    is Double -> v
    is Boolean -> if (v) 1.0 else 0.0
    else -> s(v).let { t -> if (t.isEmpty()) 0.0 else if (Regex("""[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?""").matches(t)) t.toDouble() else Double.NaN }
}
fun clamp5(v: Double) = if (v.isNaN()) 0 else floor(v + .5).coerceIn(0.0, 5.0).toInt()

private val BAD_ID = Regex("""["'<>&\s/]""")

/**
 * Prüft und bereinigt alle Daten (Laden, Import). Wirft bei unbrauchbaren Daten einen [DataError] mit Ursache,
 * repariert alles Reparierbare und sammelt Hinweise. Erwartet Maps/Listen aus JSON oder CSV.
 */
fun clean(root: Any?, today: String): Cleaned {
    val notes = ArrayList<String>()
    fun fail(m: String): Nothing = throw DataError(m)
    val x = root as? Map<*, *>
    val rawDev = x?.get("devices") as? List<*>
    val rawSw = x?.get("software") as? List<*>
    val rawExp = x?.get("expenses") as? List<*>
    if (rawDev == null || rawSw == null || rawExp == null)
        fail("Die Daten haben nicht die erwartete Struktur (Listen „devices“, „software“, „expenses“).")
    val rawInst = x["installs"] as? List<*>
    val legacy = rawInst == null

    fun ids(l: List<*>, w: String): List<Pair<String, Map<*, *>>> {
        val seen = HashSet<String>()
        return l.mapIndexed { i, o ->
            val m = o as? Map<*, *> ?: fail("$w ${i + 1}: kein gültiger Datensatz.")
            val id = s(m["id"]).ifEmpty { Env.uid() }
            if (BAD_ID.containsMatchIn(id)) fail("$w ${i + 1}: Die ID „$id“ enthält unzulässige Zeichen.")
            if (!seen.add(id)) fail("$w ${i + 1}: ID „$id“ kommt doppelt vor.")
            id to m
        }
    }
    val devs = ids(rawDev, "Gerät"); val sws = ids(rawSw, "Software")
    val insts = if (legacy) emptyList() else ids(rawInst!!, "Installation")
    val devIds = devs.map { it.first }.toSet(); val swIds = sws.map { it.first }.toSet()

    fun date(v: Any?, w: String) = s(v).also { if (it.isNotEmpty() && !isIso(it)) fail("$w: Datum „$it“ ist ungültig (erwartet JJJJ-MM-TT).") }
    fun cur(v: Any?, w: String) = s(v).ifEmpty { "EUR" }.also { if (it != "EUR" && it != "USD") fail("$w: Währung „$it“ ist ungültig (EUR oder USD).") }
    fun amount(v: Any?, w: String) = num(v).also { if (!(it >= 0 && it < Double.POSITIVE_INFINITY)) fail("$w: Betrag muss eine Zahl ≥ 0 sein.") }
    fun url(v: Any?, w: String) = s(v).also {
        if (it.isNotEmpty() && !Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(it)) fail("$w: Webadresse muss mit http:// oder https:// beginnen.")
    }
    fun text(v: Any?) = when (v) { null -> ""; is String -> v; else -> s(v) }

    val devices = devs.map { (id, o) ->
        val n = s(o["name"]); val w = "Gerät „$n“"
        if (n.isEmpty()) fail("Ein Gerät hat keinen Namen.")
        Device(id, n, s(o["maker"]), s(o["type"]), date(o["since"], w), amount(o["price"], w), cur(o["c"], w), text(o["note"]), bool(o["unused"]))
    }
    var software = sws.map { (id, o) ->
        val n = s(o["name"]); val w = "Software „$n“"; val t = s(o["type"]).ifEmpty { "app" }
        if (n.isEmpty()) fail("Eine Software hat keinen Namen.")
        if (t !in TYPES) fail("$w: Typ „$t“ ist ungültig (${TYPES.keys.joinToString(", ")}).")
        Sw(id, n, t, date(o["since"], w), bool(o["foss"]), bool(o["free"]), url(o["murl"], w), url(o["durl"], w),
            clamp5(num(o["rating"])), clamp5(num(o["imp"])), text(o["note"]), bool(o["unused"]))
    }

    var inst: List<Inst> = if (legacy) convertLegacy(sws, devIds, swIds, notes)
    else insts.map { (id, o) -> Inst(id, s(o["sid"]), s(o["dev"]), s(o["host"]), s(o["name"])) }

    // Wiederholen, bis stabil: entfernte Ziele machen darauf aufbauende Installationen ungültig
    var changed = true
    while (changed) {
        changed = false
        val known = inst.map { it.id }.toSet()
        inst = inst.filter { i ->
            val bad = when {
                i.sid !in swIds -> "gehört zu keiner Software"
                i.dev.isEmpty() == i.host.isEmpty() -> "braucht genau ein Ziel (Gerät oder Installation)"
                i.dev.isNotEmpty() && i.dev !in devIds -> "Gerät unbekannt"
                i.host.isNotEmpty() && (i.host !in known || i.host == i.id) -> "Ziel-Installation unbekannt"
                else -> null
            }
            if (bad != null) { notes += "Installation verworfen ($bad)."; changed = true }
            bad == null
        }
        val sidOf = inst.associate { it.id to it.sid }
        val up = inst.filter { it.host.isNotEmpty() }.groupBy({ it.sid }, { sidOf[it.host] })
        val above = HashMap<String, Set<String>>()
        fun reach(a: String) = above.getOrPut(a) {
            val seen = hashSetOf(a); val todo = ArrayDeque(listOf(a))
            while (todo.isNotEmpty()) up[todo.removeFirst()].orEmpty().forEach { if (it != null && seen.add(it)) todo += it }
            seen
        }
        inst = inst.filter { i ->
            val bad = i.host.isNotEmpty() && sidOf[i.host]?.let { i.sid in reach(it) } == true
            if (bad) { notes += "Installation verworfen (Zirkelbezug)."; changed = true }
            !bad
        }
    }

    val used = HashSet<String>()
    val expenses = ArrayList<Exp>()
    rawExp.forEachIndexed { i, raw ->
        val w = "Ausgabe ${i + 1}"
        val o = raw as? Map<*, *> ?: fail("$w: kein gültiger Datensatz.")
        if (s(o["sid"]) !in swIds) { notes += "$w: gehört zu keiner vorhandenen Software und wurde verworfen."; return@forEachIndexed }
        val k = s(o["k"])
        if (k !in KINDS) fail("$w: Art „$k“ ist ungültig (once, sub, don).")
        val d = s(o["d"])
        if (!isIso(d)) fail("$w: Datum „$d“ fehlt oder ist ungültig (erwartet JJJJ-MM-TT).")
        var id = s(o["id"]).ifEmpty { Env.uid() }
        if (id in used || BAD_ID.containsMatchIn(id)) id = Env.uid()
        used += id
        val r = s(o["r"]).let { if (k == "don") (if (it == "m" || it == "y") it else "once") else if (k == "sub") (if (it == "y") "y" else "m") else "once" }
        val a = amount(o["a"], w); val c = cur(o["c"], w)
        val e = if (r != "once") s(o["e"]) else ""
        if (e.isNotEmpty() && (!isIso(e) || e < d)) fail("$w: Enddatum „$e“ ist ungültig oder liegt vor dem Beginn.")
        expenses += Exp(id, s(o["sid"]), k, a, c, d, r, e)
    }

    val rawById = sws.toMap()
    val idx = expenses.indices.groupBy { expenses[it].sid }
    software = software.map { s0 ->
        var s = s0
        val l = idx[s.id].orEmpty()
        val lastSub = l.filter { expenses[it].k == "sub" }.sortedBy { expenses[it].d }.lastOrNull()
        if (s.free && l.any { expenses[it].k != "don" }) { s = s.copy(free = false); notes += "${s.name}: hat Abos/Käufe und gilt nicht mehr als kostenlos." }
        if (!s.foss && l.any { expenses[it].k == "don" }) { s = s.copy(foss = true); notes += "${s.name}: hat Spenden und gilt daher als Open Source." }
        val raw = rawById.getValue(s.id)
        if ("subOn" in raw && !bool(raw["subOn"]) && lastSub != null && expenses[lastSub].e.isEmpty()) {
            val x = expenses[lastSub]; val end = s(raw["subEnd"])
            if (end.isNotEmpty() && !isIso(end)) fail("Software „${s.name}“: Datum „$end“ ist ungültig (erwartet JJJJ-MM-TT).")
            expenses[lastSub] = x.copy(e = if (end > x.d) end else x.d)
        }
        if (s.unused) {
            if (lastSub != null) expenses[lastSub] = cap(expenses[lastSub], today)
            l.filter { expenses[it].k == "don" && expenses[it].r != "once" }.forEach { expenses[it] = cap(expenses[it], today) }
        }
        if (s.foss) s else s.copy(durl = "")
    }
    return Cleaned(Data(devices, software, inst, expenses), notes)
}

/** Altformat: Listen „devs“ und „parents“ (Einträge „softwareId“ oder „softwareId@geräteId“) werden zu Installationen. */
private fun convertLegacy(sws: List<Pair<String, Map<*, *>>>, devIds: Set<String>, swIds: Set<String>, notes: MutableList<String>): List<Inst> {
    class Old(val id: String, val devs: List<String>, var par: List<String>)
    fun list(v: Any?) = ((v as? List<*>)?.map { s(it) } ?: s(v).split("|").map { it.trim() }).filter { it.isNotEmpty() }
    val old = sws.map { (id, o) -> Old(id, list(o["devs"]), list(o["parents"] ?: o["parent"])) }
    val byId = old.associateBy { it.id }
    fun anc(id: String, v: MutableSet<String> = HashSet()): Set<String> {
        byId[id]?.par?.forEach { l -> val q = l.substringBefore("@"); if (v.add(q)) anc(q, v) }
        return v
    }
    old.forEach { o -> o.par = o.par.filter { l -> val q = l.substringBefore("@"); q != o.id && q in swIds && o.id !in anc(q) } }
    val inst = ArrayList<Inst>(); val byInst = HashMap<String, Inst>()
    fun make(sid: String, dev: String, host: String) = Inst(Env.uid(), sid, dev, host).also { inst += it; byInst[it.id] = it }
    fun root(i: Inst): String { var y: Inst? = i; repeat(60) { val z = y ?: return ""; if (z.dev.isNotEmpty()) return z.dev; y = byInst[z.host] }; return "" }
    old.forEach { o -> o.devs.distinct().filter { it in devIds }.forEach { make(o.id, it, "") } }
    var changed = true; var g = 0
    while (changed && g++ < 20) {
        changed = false
        old.forEach { o ->
            o.par.forEach { l ->
                val p = l.substringBefore("@"); val d = l.substringAfter("@", "")
                inst.filter { it.sid == p && (d.isEmpty() || root(it) == d) }.forEach { h ->
                    if (inst.none { it.sid == o.id && it.host == h.id }) { make(o.id, "", h.id); changed = true }
                }
            }
        }
    }
    if (old.any { it.devs.isNotEmpty() || it.par.isNotEmpty() }) notes += "Zuordnungen zu Geräten und Software wurden in Installationen umgewandelt."
    return inst
}

// ---- JSON ----
private fun plain(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> e.mapValues { plain(it.value) }
    is JsonArray -> e.map(::plain)
    is JsonPrimitive -> if (e.isString) e.content else e.booleanOrNull ?: e.doubleOrNull ?: throw DataError("Unerwarteter Wert „${e.content}“.")
}
fun parseJson(t: String): Any? = try { plain(Json.parseToJsonElement(t)) } catch (e: Exception) {
    throw DataError("Die Datei ist kein gültiges JSON (${e.message?.lineSequence()?.firstOrNull()?.take(160)}).")
} catch (e: StackOverflowError) { throw DataError("Die Datei ist kein gültiges JSON (zu tief verschachtelt).") }

private fun num(v: Double): JsonElement = @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class) JsonUnquotedLiteral(numText(v))

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
private val pretty = Json { prettyPrint = true; prettyPrintIndent = " " }

fun toJson(d: Data, indent: Boolean = false): String {
    val o = buildJsonObject {
        putJsonArray("devices") { d.devices.forEach { x -> addJsonObject {
            put("id", x.id); put("name", x.name); put("maker", x.maker); put("type", x.type); put("since", x.since)
            put("price", num(x.price)); put("c", x.c); put("note", x.note); put("unused", x.unused) } } }
        putJsonArray("software") { d.software.forEach { x -> addJsonObject {
            put("id", x.id); put("name", x.name); put("type", x.type); put("since", x.since); put("foss", x.foss); put("free", x.free)
            put("murl", x.murl); put("durl", x.durl); put("rating", x.rating); put("imp", x.imp); put("note", x.note); put("unused", x.unused) } } }
        putJsonArray("installs") { d.installs.forEach { x -> addJsonObject {
            put("id", x.id); put("sid", x.sid); put("dev", x.dev); put("host", x.host); put("name", x.name) } } }
        putJsonArray("expenses") { d.expenses.forEach { x -> addJsonObject {
            put("id", x.id); put("sid", x.sid); put("k", x.k); put("a", num(x.a)); put("c", x.c); put("d", x.d); put("r", x.r)
            if (x.e.isNotEmpty()) put("e", x.e) } } }
    }
    return if (indent) pretty.encodeToString(JsonElement.serializer(), o) else o.toString()
}

// ---- CSV ----
private val COLS = "t id name maker type since price c unused foss free murl durl rating imp note sid k a d r e dev host".split(" ")

fun toCsv(d: Data): String {
    fun b(v: Boolean) = if (v) "1" else "0"
    val rows = d.devices.map { mapOf("t" to "d", "id" to it.id, "name" to it.name, "maker" to it.maker, "type" to it.type, "since" to it.since,
        "price" to numText(it.price), "c" to it.c, "unused" to b(it.unused), "note" to it.note) } +
        d.software.map { mapOf("t" to "s", "id" to it.id, "name" to it.name, "type" to it.type, "since" to it.since, "unused" to b(it.unused),
            "foss" to b(it.foss), "free" to b(it.free), "murl" to it.murl, "durl" to it.durl, "rating" to "${it.rating}", "imp" to "${it.imp}", "note" to it.note) } +
        d.installs.map { mapOf("t" to "i", "id" to it.id, "name" to it.name, "sid" to it.sid, "dev" to it.dev, "host" to it.host) } +
        d.expenses.map { mapOf("t" to "e", "id" to it.id, "sid" to it.sid, "k" to it.k, "a" to numText(it.a), "c" to it.c, "d" to it.d, "r" to it.r, "e" to it.e) }
    fun q(v: String) = if (v.any { it in ",\"\r\n" }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    return (listOf(COLS.joinToString(",")) + rows.map { r -> COLS.joinToString(",") { q(r[it].orEmpty()) } }).joinToString("\n")
}

private fun csvRows(t: String): List<List<String>> {
    val rows = ArrayList<List<String>>(); var r = ArrayList<String>(); val v = StringBuilder(); var quoted = false; var i = 0
    while (i < t.length) {
        val c = t[i]
        when {
            quoted -> if (c != '"') v.append(c) else if (t.getOrNull(i + 1) == '"') { v.append('"'); i++ } else quoted = false
            c == '"' -> quoted = true
            c == ',' -> { r += v.toString(); v.clear() }
            c == '\n' -> { r += v.toString(); rows += r; r = ArrayList(); v.clear() }
            c != '\r' -> v.append(c)
        }
        i++
    }
    if (v.isNotEmpty() || r.isNotEmpty()) { r += v.toString(); rows += r }
    return rows
}

fun parseCsv(t: String): Map<String, Any?> {
    val rows = csvRows(t); val h = rows.firstOrNull().orEmpty()
    val tc = h.indexOf("t")
    if (tc < 0) throw DataError("CSV: Die Kopfzeile mit der Spalte „t“ (Datensatzart) fehlt. Spalten müssen durch Kommas getrennt sein.")
    val names = mapOf("d" to "devices", "s" to "software", "i" to "installs", "e" to "expenses")
    val o = names.values.associateWith { ArrayList<Any?>() }
    rows.drop(1).forEachIndexed { n, r ->
        if (r.all { it.isEmpty() }) return@forEachIndexed
        val l = names[r.getOrNull(tc)] ?: throw DataError("CSV Zeile ${n + 2}: Datensatzart „${r.getOrNull(tc).orEmpty()}“ unbekannt (erlaubt: d, s, i, e).")
        o.getValue(l) += h.mapIndexedNotNull { i, k ->
            val v = r.getOrNull(i)
            if (k.isEmpty() || k == "t" || v.isNullOrEmpty()) null else k to if (k == "devs" || k == "parents") v.split("|") else v
        }.toMap()
    }
    return if (o.getValue("installs").isEmpty() && ("parents" in h || "devs" in h)) o - "installs" else o
}

/** Liest eine Import-Datei; die Endung entscheidet, sonst der Inhalt. */
fun parseFile(name: String, text: String): Any? {
    val t = text.removePrefix("\uFEFF")
    val csv = when { name.endsWith(".csv", true) -> true; name.endsWith(".json", true) -> false; else -> t.trimStart().firstOrNull().let { it != '{' && it != '[' } }
    return if (csv) parseCsv(t) else parseJson(t)
}
