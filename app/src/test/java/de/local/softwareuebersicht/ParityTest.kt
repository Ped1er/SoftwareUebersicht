package de.local.softwareuebersicht

import com.ibm.icu.text.Collator
import com.ibm.icu.util.ULocale
import de.local.softwareuebersicht.core.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Vergleicht die Kotlin-Logik mit Sollwerten aus dem Original-JavaScript (tools/golden.cjs). */
class ParityTest {
    private val file = File(System.getProperty("golden") ?: "")
    private val g by lazy { Json.parseToJsonElement(file.readText()).jsonObject }
    private val today by lazy { g.str("today") }
    private var n = 0

    @Before fun setup() {
        val c = Collator.getInstance(ULocale.GERMAN)
        Env.compare = Comparator { a, b -> c.compare(a, b) }
        Env.uid = { "u${n++}" }
    }
    private fun JsonElement.str(k: String) = jsonObject[k]!!.jsonPrimitive.content
    private fun JsonElement.strs(k: String) = jsonObject[k]!!.jsonArray.map { it.jsonPrimitive.content }
    private fun load(e: JsonElement) = clean(parseJson(e.toString()), today).data
    private fun nums(e: JsonElement) = e.jsonObject.mapValues { it.value.jsonPrimitive.double }
    private fun same(m: String, a: Map<String, Double>, b: Map<String, Double>) {
        assertEquals(m, a.keys, b.keys); a.forEach { (k, v) -> assertTrue("$m $k $v ${b[k]}", abs(v - b[k]!!) < 1e-6) }
    }
    private fun ser(m: String, e: JsonElement, s: Series) {
        assertEquals(m, e.jsonObject.keys, s.keys)
        e.jsonObject.forEach { (c, l) ->
            assertEquals(m, l.jsonArray.map { it.jsonArray[0].jsonPrimitive.content }, s[c]!!.map { it.first })
            l.jsonArray.forEachIndexed { i, p -> assertEquals(m, p.jsonArray[1].jsonPrimitive.double, s[c]!![i].second, 1e-6) }
        }
    }

    @Test fun cases() {
        assumeTrue(file.exists())
        g["cases"]!!.jsonArray.forEachIndexed { no, c ->
            val m = "Fall $no"; n = 0
            val r = try { clean(parseJson(c.str("raw")), today) } catch (e: DataError) {
                assertEquals(m, c.jsonObject["err"]?.jsonPrimitive?.content, e.message); return@forEachIndexed
            }
            assertNull("$m sollte scheitern", c.jsonObject["err"])
            assertEquals(m, c.str("pretty"), toJson(r.data, true))
            assertEquals(m, c.strs("notes").sorted(), r.notes.sorted())
            assertEquals(m, r.data, clean(parseJson(toJson(r.data)), today).data)
            val calc = Calc(r.data, today); val o = c.jsonObject["calc"]!!
            assertEquals(m, o.str("csv"), toCsv(r.data))
            assertEquals(m, r.data, clean(parseCsv(toCsv(r.data)), today).data)
            r.data.software.forEach { s ->
                val x = o.jsonObject["sw"]!!.jsonObject[s.id]!!; val t = "$m ${s.id}"
                same(t, nums(x.jsonObject["cost"]!!), calc.cost(s))
                assertEquals(t, x.str("fm"), moneyMap(calc.cost(s)))
                assertEquals(t, x.jsonObject["pays"]!!.jsonArray.map { p -> p.jsonArray.let { Pay(it[0].jsonPrimitive.content, it[1].jsonPrimitive.double, it[2].jsonPrimitive.content, it[3].jsonPrimitive.content) } }, calc.pays(s))
                assertEquals(t, x.str("on").toBoolean(), calc.isOn(s))
                assertEquals(t, x.str("cur"), calc.current(s)?.id.orEmpty())
                assertEquals(t, x.str("plan"), calc.planned(s)?.id.orEmpty())
                assertEquals(t, x.str("next"), calc.nextSub(s)?.let { it.x.id + it.d }.orEmpty())
                ser(t, x.jsonObject["sub"]!!, calc.subSeries(s)); ser(t, x.jsonObject["don"]!!, calc.donSeries(s))
                assertEquals(t, x.strs("dups"), calc.dups(s.name, s.id).map { it.id })
                assertEquals(t, x.strs("pres"), calc.presence(s).sorted())
                assertEquals(t, x.strs("desc").distinct(), calc.desc(s).sorted()); assertEquals(t, x.strs("ancs").distinct(), calc.ancs(s).sorted())
                assertEquals(t, x.strs("chk"), CHECKS.keys.map { calc.check(it, s).toString() })
                assertEquals(t, x.str("where"), calc.where(s))
                assertEquals(t, x.str("col").toInt(), tileColor(s.name)); assertEquals(t, x.str("ltr"), initial(s.name))
                assertEquals(t, x.strs("gr"), listOf("abc", "imp", "rat").map { groupTitle(s, it) })
                assertEquals(t, x.str("months").toInt(), calc.months(s))
            }
            r.data.installs.forEach { i ->
                val x = o.jsonObject["inst"]!!.jsonObject[i.id]!!
                assertEquals(m, listOf(x.str("l"), x.str("p"), x.str("n"), x.str("r")), listOf(calc.label(i), calc.place(i), calc.iname(i), calc.rootDev(i)))
            }
            SORTS.keys.forEach { k -> assertEquals("$m $k", o.jsonObject["sort"]!!.strs(k), r.data.software.sortedWith(calc.comparator(k)).map { it.id }) }
            assertEquals(m, o.strs("hosts"), r.data.installs.sortedWith(calc.hostOrder).map { it.id })
            assertEquals(m, o.strs("upc"), calc.upcoming.map { it.x.id + it.d + calc.rel(it.d) })
            same(m, nums(o.jsonObject["mon"]!!), calc.perMonth)
            assertEquals(m, o.str("monf"), moneyMap(calc.perMonth, "<br>", 12.0))
            o.jsonObject["tot"]!!.jsonArray.map { it.jsonPrimitive.double }.zip(listOf(calc.total("EUR"), calc.total("USD"), calc.donated("EUR"), calc.donated("USD"))).forEach { (a, b) -> assertEquals(m, a, b, 1e-6) }
            listOf("EUR", "USD").forEachIndexed { i, cu -> same(m, nums(o.jsonObject["year"]!!.jsonArray[i]), calc.yearly(cu).mapKeys { it.key.toString() }) }
            assertEquals(m, o.strs("di"), r.data.devices.map { deviceIcon(it.type, it.name) })
            assertEquals(m, o.jsonObject["ideas"]!!.jsonArray.map { Idea(it.jsonArray[0].jsonPrimitive.content, it.jsonArray[1].jsonArray.map { id -> calc.sw(id.jsonPrimitive.content)!! }) }, calc.ideas)
            c.jsonObject["merge"]?.let { x ->
                assertEquals("$m merge", parseJson(x.jsonObject["r"].toString()), parseJson(toJson(merge(r.data, calc.sw(x.str("a"))!!, calc.sw(x.str("b"))!!))))
            }
        }
    }

    @Test fun blends() {
        assumeTrue(file.exists())
        g["blends"]!!.jsonArray.forEachIndexed { i, b ->
            val (x, c) = blend(load(b.jsonObject["a"]!!), load(b.jsonObject["b"]!!))
            assertEquals("Blend $i", parseJson(b.jsonObject["x"].toString()), parseJson(toJson(x)))
            assertEquals("Blend $i", b.str("t"), c.toString())
        }
    }

    @Test fun shared() {
        assertEquals("https://de.wikipedia.org/wiki/Signal_(Messenger)" to "Signal", parseShared("https://de.wikipedia.org/wiki/Signal_(Messenger)", "Signal"))
        assertEquals("https://a.de/x" to "Mein Titel", parseShared("Mein Titel (https://a.de/x).", ""))
        assertEquals("" to "nur Text", parseShared("nur Text\nmehr", " ")); assertEquals("" to "", parseShared("", ""))
    }

    @Test fun rotation() {
        assertEquals(listOf("d1|a", "d2|c") to listOf("d2|b"), AutoBackup.rotate(listOf("d1|a", "d2|b"), "d2", "c"))
        assertEquals(listOf("alt|a", "d2|c") to emptyList<String>(), AutoBackup.rotate(listOf("alt|a"), "d2", "c"))
        assertEquals(listOf("alt|a") + (1..6).map { "d$it|$it" } + "d8|8" to emptyList<String>(), AutoBackup.rotate((1..6).map { "d$it|$it" } + "alt|a", "d8", "8"))
        assertEquals((2..7).map { "d$it|$it" } + "d8|8" to listOf("d1|1"), AutoBackup.rotate((1..7).map { "d$it|$it" }, "d8", "8"))
    }

    @Test fun reminders() {
        fun x(id: String, d: String, r: String = "y", k: String = "sub") = Exp(id, "s", k, 9.0, "EUR", d, r)
        fun due(vararg e: Exp, unused: Boolean = false) = Calc(Data(software = listOf(Sw("s", "S", foss = true, unused = unused)), expenses = e.toList()), "2026-12-27").reminders().map { it.first.d to it.second }
        assertEquals(listOf("2027-01-10" to 14), due(x("a", "2025-01-10"))); assertEquals(emptyList<Any>(), due(x("a", "2025-01-11")))
        assertEquals(listOf("2026-12-28" to 1), due(x("a", "2020-12-28", k = "don"))); assertEquals(listOf("2026-12-27" to 1), due(x("a", "2020-12-27")))
        assertEquals(emptyList<Any>(), due(x("a", "2025-01-01", "m"))); assertEquals(emptyList<Any>(), due(x("a", "2025-01-10"), unused = true))
        assertEquals(emptyList<Any>(), due(x("a", "2025-01-10").copy(e = "2027-01-05")))
    }

    @Test fun inputs() {
        assertEquals(listOf(4.99, 4.99, 1859.0, 1859.5, 1859.5, 0.0, null, null, null, 0.5, 12.0, null),
            listOf("4,99", "4.99", "1.859", "1.859,50", "1859,5", "", "abc", "-3", "1,2,3", ",5", "12 €", ",").map { if (it == ",") null else parseAmount(it) })
        assertEquals(listOf("", "https://a.de", "https://a.de", "http://a.de"), listOf(" ", "a.de", "HTTPS://a.de", "http://a.de").map(::webUrl))
        assertEquals(listOf(true, true, false, false, false), listOf("https://a.de/x?y=1", "http://localhost:80", "https://", "https://a b", "x").map(::isUrl))
        assertEquals("2024-02-29", addDate("2024-01-31", 1, "m")); assertEquals("2025-02-28", addDate("2024-02-29", 1, "y"))
        assertThrows(DataError::class.java) { parseJson("{kaputt") }
        assertThrows(DataError::class.java) { parseCsv("a;b\n1;2") }
    }
}
