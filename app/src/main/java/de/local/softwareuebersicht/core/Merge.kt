package de.local.softwareuebersicht.core

/** Zwei Einträge zu einem machen: Installationen, Ausgaben und fehlende Angaben von [a] wandern zu [b]. */
fun merge(data: Data, a: Sw, b: Sw): Data {
    val inst = LinkedHashMap<String, Inst>().apply { data.installs.forEach { put(it.id, it) } }
    val gone = HashSet<String>()
    fun fold(x: String, y: String) {
        inst.values.filter { it.host == x }.map { it.id }.forEach { kid ->
            val k = inst.getValue(kid)
            val t = inst.values.find { it.id != kid && it.host == y && it.sid == k.sid && it.name == k.name }
            if (t != null) fold(kid, t.id) else inst[kid] = k.copy(host = y)
        }
        gone += x
    }
    data.installs.filter { it.sid == a.id }.map { it.id }.forEach { id ->
        val i = inst.getValue(id)
        val t = inst.values.find { it.sid == b.id && it.dev == i.dev && it.host == i.host && it.name == i.name }
        if (t != null) fold(id, t.id) else inst[id] = i.copy(sid = b.id)
    }
    val moved = data.expenses.filter { it.sid == a.id }
    val foss = b.foss || moved.any { it.k == "don" }
    val n = b.copy(
        free = b.free && moved.none { it.k != "don" }, foss = foss,
        murl = b.murl.ifEmpty { a.murl }, rating = if (b.rating > 0) b.rating else a.rating, imp = if (b.imp > 0) b.imp else a.imp,
        durl = if (foss) b.durl.ifEmpty { a.durl } else b.durl,
        since = if (a.since.isNotEmpty() && (b.since.isEmpty() || a.since < b.since)) a.since else b.since,
        note = if (a.note.isNotEmpty() && a.note !in b.note) listOf(b.note, a.note).filter { it.isNotEmpty() }.joinToString("\n") else b.note,
        unused = b.unused && a.unused,
    )
    return data.copy(
        software = data.software.filter { it.id != a.id }.map { if (it.id == b.id) n else it },
        installs = inst.values.filter { it.id !in gone },
        expenses = data.expenses.map { if (it.sid == a.id) it.copy(sid = b.id) else it },
    )
}

data class Counts(var d: Int = 0, var s: Int = 0, var i: Int = 0, var e: Int = 0, var f: Int = 0) {
    override fun toString(): String {
        fun pl(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"
        return listOfNotNull(pl(d, "Gerät", "Geräte"), pl(s, "Software", "Software"), pl(i, "Installation", "Installationen"),
            pl(e, "Ausgabe", "Ausgaben"), pl(f, "leeres Feld", "leere Felder")).joinToString(", ")
    }
}

/** Import „Nur Neues ergänzen“: Vorhandenes bleibt, leere Felder werden gefüllt, gleiche Namen nicht doppelt angelegt. */
fun blend(old: Data, n: Data): Pair<Data, Counts> {
    val c = Counts(); val m = HashMap<String, String>()
    fun <T> match(l: List<T>, news: List<T>, id: (T) -> String, same: (T, T) -> Boolean, fill: (T, T) -> T, added: () -> Unit): List<T> {
        val res = LinkedHashMap<String, T>().apply { l.forEach { put(id(it), it) } }
        val oldIds = res.keys.toSet(); val ids = news.map(id).toSet()
        news.forEach { o ->
            val q = if (id(o) in oldIds) id(o) else l.filter { id(it) !in ids && same(it, o) }.singleOrNull()?.let(id)
            if (q != null) { m[id(o)] = q; res[q] = fill(res.getValue(q), o) } else { m[id(o)] = id(o); res[id(o)] = o; added() }
        }
        return res.values.toList()
    }
    fun str(a: String, b: String) = if (a.isEmpty() && b.isNotEmpty()) { c.f++; b } else a
    fun int(a: Int, b: Int) = if (a == 0 && b != 0) { c.f++; b } else a
    val devices = match(old.devices, n.devices, { it.id }, { a, b -> norm(a.name) == norm(b.name) }, { q, o ->
        val price = q.price == 0.0 && o.price != 0.0
        if (price) c.f++
        q.copy(maker = str(q.maker, o.maker), type = str(q.type, o.type), since = str(q.since, o.since),
            price = if (price) o.price else q.price, c = if (price) o.c else q.c, note = str(q.note, o.note))
    }) { c.d++ }
    val software = match(old.software, n.software, { it.id }, { a, b -> a.type == b.type && norm(a.name) == norm(b.name) }, { q, o ->
        q.copy(since = str(q.since, o.since), murl = str(q.murl, o.murl), durl = if (q.foss) str(q.durl, o.durl) else q.durl,
            rating = int(q.rating, o.rating), imp = int(q.imp, o.imp), note = str(q.note, o.note))
    }) { c.s++ }
    val installs = old.installs.toMutableList(); val have = old.installs.map { it.id }.toSet(); val mi = HashMap<String, String>()
    var rest = n.installs; var size = -1
    while (rest.isNotEmpty() && rest.size != size) {
        size = rest.size
        rest = rest.filter { i ->
            if (i.id in have) { mi[i.id] = i.id; return@filter false }
            if (i.host.isNotEmpty() && i.host !in mi) return@filter true
            val o = i.copy(sid = m.getValue(i.sid), dev = if (i.dev.isNotEmpty()) m.getValue(i.dev) else "", host = mi[i.host].orEmpty())
            val t = installs.find { it.sid == o.sid && it.dev == o.dev && it.host == o.host && it.name == o.name }
            if (t != null) mi[i.id] = t.id else { installs += o; mi[i.id] = o.id; c.i++ }
            false
        }
    }
    val expenses = old.expenses.toMutableList(); val ei = old.expenses.map { it.id }.toSet()
    n.expenses.forEach { o ->
        val sid = m.getValue(o.sid)
        if (o.id in ei || expenses.any { it.sid == sid && it.k == o.k && it.a == o.a && it.c == o.c && it.d == o.d && it.r == o.r }) return@forEach
        expenses += o.copy(sid = sid); c.e++
    }
    return Data(devices, software, installs, expenses) to c
}
