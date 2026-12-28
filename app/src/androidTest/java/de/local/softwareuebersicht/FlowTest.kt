package de.local.softwareuebersicht

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.local.softwareuebersicht.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Bedient die echte Oberfläche; Beispiel aus Abschnitt 16 der Beschreibung. Löscht die Daten der Debug-App. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class FlowTest {
    @get:Rule val c = createAndroidComposeRule<MainActivity>()
    private val st get() = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App).state
    private val ex = Data(
        listOf(Device("lap", "Laptop", price = 900.0), Device("pc", "PC", price = 1200.0), Device("ipad", "iPad", price = 500.0), Device("srv", "Server", price = 600.0)),
        listOf(Sw("fed", "Fedora", "os", foss = true, free = true), Sw("gno", "GNOME", "de"), Sw("spo", "Spotify"), Sw("pro", "Proxmox", "os"), Sw("deb", "Debian", "os"), Sw("ngx", "nginx")),
        listOf(Inst("f1", "fed", "lap"), Inst("f2", "fed", "pc"), Inst("g1", "gno", host = "f1"), Inst("s1", "spo", host = "f1"), Inst("s2", "spo", "ipad"),
            Inst("p1", "pro", "srv"), Inst("d1", "deb", host = "p1", name = "VM Web"), Inst("d2", "deb", host = "p1", name = "VM DB"), Inst("n1", "ngx", host = "d1")),
        listOf(Exp("e1", "spo", "sub", 10.99, "EUR", "2025-01-01", "m"), Exp("e2", "fed", "don", 10.0, "EUR", "2024-01-01", "y")),
    )
    private fun ui(f: () -> Unit) { c.runOnUiThread(f); c.waitForIdle() }
    private fun click(t: String) { c.waitUntilAtLeastOneExists(hasText(t) and hasClickAction()); c.onAllNodes(hasText(t) and hasClickAction()).onLast().performClick(); c.waitForIdle() }
    private fun desc(t: String) { c.onAllNodesWithContentDescription(t).onFirst().performClick(); c.waitForIdle() }
    private fun sees(t: String) = c.waitUntilAtLeastOneExists(hasText(t, substring = true), 4000)
    private fun scrollTo(t: String) { c.onNode(hasScrollToNodeAction() and hasAnyDescendant(isHeading())).performScrollToNode(hasText(t, substring = true)); c.waitForIdle() }
    private fun type(label: String, v: String) { c.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextReplacement(v); c.waitForIdle() }

    @Before fun reset() = ui { st.closeForm(); st.sheet = null; st.ask?.result?.complete(0); st.filter = Filter(); st.sort = "imp"; st.deep = false; st.tab("/"); st.commit(ex); st.hideSnack() }

    @Test fun deviceLifecycle() {
        desc("Gerät hinzufügen"); click("Speichern"); sees("Bitte einen Namen eingeben.")
        type("Name", "Handy"); c.onNodeWithText("Bitte einen Namen eingeben.").assertDoesNotExist()
        type("Preis", "1.859,50"); click("Speichern")
        assertEquals(1859.5, st.data.devices.single { it.name == "Handy" }.price, 0.0)
        click("Handy"); desc("Bearbeiten"); c.onNodeWithText("Löschen (nicht mehr genutzt)").performScrollTo(); click("Löschen (nicht mehr genutzt)"); click("Markieren")
        sees("Als „nicht mehr genutzt“ markiert"); assertTrue(st.data.devices.last().unused); assertNull(st.form)
        click("Löschen"); click("Löschen"); sees("Endgültig gelöscht"); assertEquals(4, st.data.devices.size); assertEquals("/", st.stack.last().route)
        click("Rückgängig"); assertEquals(5, st.data.devices.size)
        ui { st.kill(st.data.devices[0]) }; sees("„Laptop“ hat noch 1 zugeordnete Software (Fedora)"); click("OK"); assertEquals(5, st.data.devices.size)
    }

    @Test fun softwareForm() {
        click("Software"); desc("Software hinzufügen")
        type("Name", "spotify"); sees("Schon eingetragen")
        type("Name", "uBlock"); click("Typ"); click("Extension"); click("Speichern"); sees("Extensions müssen mindestens einer anderen Software zugeordnet sein.")
        c.onNodeWithText("Installation hinzufügen").performScrollTo().performClick(); c.waitForIdle()
        sees("Andere Software"); c.onNode(hasText("Debian · VM Web · Server") and hasClickAction()).performClick().performClick(); click("Fertig")
        c.waitUntil(4000) { c.onAllNodesWithText("Fertig").fetchSemanticsNodes().isEmpty() }
        assertEquals(listOf("", "Instanz 2"), (st.form as SoftwareForm).rows.map { it.name })
        c.activityRule.scenario.recreate(); c.waitForIdle()
        type("Herstellerwebseite", "ublock.org"); click("Speichern"); assertNull(st.form)
        val s = st.data.software.last(); assertEquals("https://ublock.org", s.murl); assertEquals(listOf("d1", "d1"), st.calc.installsOf(s).map { it.host })
        // Entfernen blockiert, solange Software darunter sitzt
        ui { st.go("/s/deb") }; desc("Bearbeiten")
        ui { (st.form as SoftwareForm).rows.removeAt(0) }; click("Speichern"); sees("Auf entfernten Installationen laufen noch: nginx, uBlock.")
        c.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; sees("Änderungen verwerfen?"); click("Verwerfen"); c.waitForIdle(); assertNull(st.form); assertEquals(11, st.data.installs.size)
    }

    @Test fun expenses() {
        ui { st.go("/s/spo") }; scrollTo("Einmalkauf")
        c.onNode(hasText("Abo") and hasClickAction()).performClick(); c.waitForIdle()
        click("Speichern"); sees("Der Betrag muss größer als 0 sein.")
        type("Betrag", "4,99"); click("jährlich"); click("Speichern"); assertNull(st.form)
        val x = st.data.expenses.last(); assertEquals(listOf("sub", 4.99, "y", st.today), listOf(x.k, x.a, x.r, x.d))
        scrollTo("Abo · jährlich"); click("Abo · jährlich"); c.onNodeWithText("Ausgabe löschen").performScrollTo().performClick(); sees("Ausgabe gelöscht"); assertEquals(2, st.data.expenses.size)
        click("Rückgängig"); assertEquals(3, st.data.expenses.size)
        ui { st.drop(st.calc.sw("spo")!!) }; click("Markieren"); assertEquals(st.today, st.data.expenses.last().e); assertFalse(st.calc.isOn(st.calc.sw("spo")!!))
        // Kostenlos ohne Open Source: vorhandene Ausgaben nur nach Rückfrage löschen
        desc("Bearbeiten"); c.onNodeWithText("Kostenlos").performScrollTo().performClick(); click("Speichern"); sees("Ausgaben löschen?"); click("Abbrechen"); assertNotNull(st.form)
        click("Speichern"); click("Löschen"); assertEquals(1, st.data.expenses.size); scrollTo("keine Ausgaben möglich")
    }

    @Test fun contextPages() {
        click("Server"); sees("Debian · VM Web"); sees("Debian · VM DB"); scrollTo("Auch untergeordnete"); click("Auch untergeordnete Software anzeigen (3)"); scrollTo("unter Debian · VM Web")
        ui { st.go("/i/d2") }; scrollTo("Enthaltene Software"); c.onNodeWithText("nginx").assertDoesNotExist()
        ui { st.go("/i/f2") }; scrollTo("Vorhandene zuordnen"); c.onNodeWithText("GNOME").assertDoesNotExist()
        click("Vorhandene zuordnen"); click("GNOME"); click("Speichern"); assertTrue(st.data.installs.any { it.sid == "gno" && it.host == "f2" }); scrollTo("GNOME")
        ui { st.go("/s/fed") }; scrollTo("unter Fedora · PC"); scrollTo("unter Fedora · Laptop")
        ui { st.openMerge(st.calc.sw("ngx")!!) }; click("Spotify"); click("Weiter"); click("Zusammenführen"); assertNull(st.calc.sw("ngx")); assertEquals("/s/spo", st.stack.last().route)
        click("Rückgängig"); assertNotNull(st.calc.sw("ngx"))
    }

    @Test fun tabsAndFilters() {
        click("Software"); sees("6 Einträge"); c.onNodeWithContentDescription("Software suchen").performTextInput("de"); sees("1 Eintrag"); desc("Suche leeren")
        click("Open Source"); sees("1 Eintrag"); click("Open Source")
        ui { st.filter = Filter(dev = "srv") }; sees("3 Einträge"); sees("Debian · VM DB"); click("Statistik"); sees("Anstehende Zahlungen"); sees("Spotify")
        click("Noch nicht bewertet"); sees("Nacheinander bewerten"); click("Nacheinander bewerten"); sees("1 von 6"); desc("Bewertung 4 von 5"); click("Weiter"); sees("2 von 6"); click("Fertig")
        assertEquals(1, st.data.software.count { it.rating == 4 })
        ui { st.wipe() }; click("Alles löschen"); sees("Noch keine Geräte"); click("Rückgängig"); assertEquals(6, st.data.software.size)
    }

    @Test fun importsAndPersistence() {
        ui { st.import("x.csv", "a;b") }; sees("Import fehlgeschlagen"); click("OK")
        ui { st.import("x.json", toJson(ex.copy(devices = ex.devices + Device("neu", "Neu")))) }; sees("Neu für dich: 1 Gerät."); click("Nur Neues ergänzen"); assertEquals(5, st.data.devices.size)
        ui { st.import("download", toCsv(ex)) }; click("Alles ersetzen"); assertEquals(ex, st.data)
        assertEquals(ex, AppState(InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App).data)
        assertTrue(st.snaps().size in 1..5)
        ui { st.restoreSnap(st.snaps().first()) }; click("Wiederherstellen"); assertEquals(5, st.data.devices.size)
    }

    // ---- Regressionen aus der ersten Prüfung ----
    @Test fun oddIdsAndNumbers() {
        val ids = listOf("h", "q", "a", "n", "g", "t0", "row-h", "scope", "none")
        ui { st.commit(Data(listOf(Device("dv", "Ding")), ids.map { Sw(it, "S$it", foss = true, durl = "https://$it.de", rating = 5, imp = 5) }, ids.map { Inst(it, it, "dv") })) }
        ui { st.go("/d/dv") }; scrollTo("Srow-h"); ui { st.tab("/st") }; scrollTo("Spendenideen"); ui { st.tab("/sw") }; scrollTo("St0")
        ui { st.openMerge(st.data.software[0]) }; sees("Welcher Eintrag"); ui { st.closeForm() }
        ui { st.import("x.json", """{"devices":[{"id":"d1","name":1e400,"price":1e400}],"software":[],"expenses":[]}""") }; sees("Import fehlgeschlagen"); click("OK")
    }

    @Test fun sameErrorScrollsUpAgain() {
        ui { st.openForm(SoftwareForm(st, null)) }; click("Speichern"); sees("Bitte einen Namen eingeben.")
        c.onNode(hasText("Notiz") and hasSetTextAction()).performScrollTo(); c.onNodeWithText("Bitte einen Namen eingeben.").assertIsNotDisplayed()
        click("Speichern"); c.onNodeWithText("Bitte einen Namen eingeben.").assertIsDisplayed()
    }

    @Test fun draftsSurviveProcessDeath() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
        fun reborn(): AppState { var x: AppState? = null; ui { val t = st.saveUi(); x = AppState(app).apply { restoreUi(t) } }; return x!! }
        ui { st.go("/s/spo"); st.sort = "abc"; st.filter = Filter(dev = "srv", q = "x"); st.openForm(SoftwareForm(st, st.calc.sw("spo"))) }
        type("Notiz", "Entwurf „a“, \"b\"\nneu"); ui { (st.form as SoftwareForm).add("pc", "") }
        reborn().let { n ->
            val f = n.form as SoftwareForm; assertEquals("Entwurf „a“, \"b\"\nneu", f.note); assertEquals(3, f.rows.size); assertEquals("s1", f.rows[0].id); assertTrue(f.dirty)
            assertEquals("/s/spo", n.stack.last().route); assertEquals("abc", n.sort); assertEquals(Filter(dev = "srv", q = "x"), n.filter)
        }
        ui { st.openForm(DeviceForm(st, st.calc.dev("pc"))) }; assertFalse(reborn().form!!.dirty)
        ui { st.openForm(ExpenseForm(st, st.calc.sw("spo")!!, null, "once")); (st.form as ExpenseForm).a = "7" }; (reborn().form as ExpenseForm).let { assertEquals("once", it.k); assertEquals("7", it.a); assertNull(it.o) }
        ui { st.assignTo(st.calc.sw("fed")!!); (st.form as AssignForm).apply { picked = setOf("ngx", "pro"); scope = setOf("f2") } }; (reborn().form as AssignForm).let { assertEquals(setOf("ngx", "pro"), it.picked); assertEquals(setOf("f2"), it.scope) }
        ui { st.openMerge(st.calc.sw("ngx")!!); (st.form as MergeForm).to = "spo" }; assertEquals("spo", (reborn().form as MergeForm).to)
    }

    @Test fun draftWithoutSavedWindow() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as App
        fun reborn(): AppState { var x: AppState? = null; ui { st.keepDraft(); x = AppState(app).apply { restoreUi(null) } }; return x!! }
        ui { st.openForm(DeviceForm(st, null)) }; assertNull(reborn().form)
        type("Name", "Halb fertig"); assertEquals("Halb fertig", (reborn().form as DeviceForm).name)
        ui { st.closeForm() }; assertNull(reborn().form)
        ui { st.go("/s/ngx"); st.go("/s/spo"); st.openMerge(st.calc.sw("spo")!!); (st.form as MergeForm).to = "ngx" }; click("Weiter"); click("Zusammenführen")
        assertEquals(listOf("/", "/s/ngx"), st.stack.map { it.route })
    }

    @Test fun backupsAreProtected() {
        val p = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("app", 0)
        p.edit().putString("autoOwn", "2026-12-26|a\n2026-12-27|b").commit()
        ui { st.rate(st.data.software[0], "rating", 2) }; assertEquals("2026-12-26|a\n2026-12-27|b", p.getString("autoOwn", ""))
        ui { st.commit(Data()); st.commit(ex) }; assertEquals("alt|a\nalt|b", p.getString("autoOwn", ""))
        p.edit().remove("autoOwn").commit()
    }

    @Test fun smallFixes() {
        ui { st.filter = Filter(dev = "pc"); st.commit(st.data.copy(devices = st.data.devices.filter { it.id != "pc" }, installs = st.data.installs.filter { it.dev != "pc" })) }; assertEquals("", st.filter.dev)
        click("Statistik"); click("Ohne Herstellerwebseite"); assertEquals("/sw", st.stack.last().route); ui { st.back() }; assertEquals("/st", st.stack.last().route)
        click("Nacheinander bewerten"); click("Überspringen"); desc("Bewertung 3 von 5"); sees("2 von 6"); c.activityRule.scenario.recreate(); sees("2 von 6"); click("Fertig")
        ui { st.drop(st.calc.sw("spo")!!) }; click("Markieren"); sees("Rückgängig"); ui { st.rate(st.calc.sw("spo")!!, "rating", 1) }
        c.waitUntil(3000) { c.onAllNodesWithText("Rückgängig").fetchSemanticsNodes().isEmpty() }
    }
}
