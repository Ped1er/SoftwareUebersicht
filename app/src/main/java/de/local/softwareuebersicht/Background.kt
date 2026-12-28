package de.local.softwareuebersicht

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import de.local.softwareuebersicht.core.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Erinnerungen vor Jahresabbuchungen: einmal täglich gegen 9 Uhr, ohne Google-Dienste und ohne Dauerdienst. */
object Reminders {
    private const val CHANNEL = "due"
    private fun alarm(ctx: Context) = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context, on: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (!on) return am.cancel(alarm(ctx))
        val nine = LocalTime.of(9, 0)
        val day = if (LocalTime.now() < nine) LocalDate.now() else LocalDate.now().plusDays(1)
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, day.atTime(nine).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, alarm(ctx))
    }

    /** Zeigt alles Fällige, jede Stufe (14 Tage, 1 Tag) nur einmal. */
    fun check(ctx: Context, st: AppState) {
        if (!st.remind) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.areNotificationsEnabled()) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Anstehende Jahreszahlungen", NotificationManager.IMPORTANCE_DEFAULT))
        val prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        val seen = prefs.getStringSet("reminded", emptySet())!!; val now = HashSet<String>()
        st.calc.reminders().forEach { (u, stage) ->
            val key = "${u.x.id}|${u.d}|$stage"; now += key
            if (key in seen) return@forEach
            val open = Intent(ctx, MainActivity::class.java).setAction(MainActivity.OPEN).putExtra("route", "/s/${u.s.id}")
            nm.notify(u.x.id, 1, NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("${u.s.name}: ${money(u.x.a, u.x.c)} ${st.calc.rel(u.d)}")
                .setContentText("${if (u.x.k == "don") "Die jährliche Spende" else "Das Jahresabo"} wird am ${deDate(u.d)} abgebucht.")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(ctx, u.x.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        }
        prefs.edit { putStringSet("reminded", now) }
    }
}

/** Täglicher Wecker; nach Neustart oder App-Update wird er neu gestellt. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val st = (context.applicationContext as App).state
        if (intent.action != null) Reminders.schedule(context, st.remind)
        st.tick(); Reminders.check(context, st)
    }
}

/**
 * Automatische Sicherung als JSON in einen selbst gewählten Ordner. Jede Sicherung ist eine neue Datei, überschrieben wird nie.
 * Gelöscht werden nur Dateien, die diese Installation selbst geschrieben hat (Liste in [AppState]).
 */
object AutoBackup {
    const val KEEP = 7

    /** Schreibt die Sicherung und liefert ihre Dokument-ID. Wirft bei Fehlern. */
    fun write(ctx: Context, tree: Uri, day: String, text: String): String {
        val r = ctx.contentResolver
        val name = "software-auto-$day-${LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HHmmss"))}.json"
        val new = DocumentsContract.createDocument(r, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), "application/json", name)
            ?: error("Datei konnte nicht angelegt werden")
        try { (r.openOutputStream(new, "w") ?: error("Datei nicht beschreibbar")).use { it.write(text.toByteArray()) } }
        catch (e: Exception) { runCatching { DocumentsContract.deleteDocument(r, new) }; throw e }
        return DocumentsContract.getDocumentId(new)
    }
    fun delete(ctx: Context, tree: Uri, id: String) { runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) } }

    /** Einträge „Tag|ID“, älteste zuerst: Welche bleiben nach einer neuen Sicherung am [day], welche dürfen weg? */
    fun rotate(own: List<String>, day: String, id: String): Pair<List<String>, List<String>> {
        // „alt“ = Stand vor einem Austausch aller Daten; zählt getrennt, damit er keine früheren Tage verdrängt
        val (alt, days) = own.partition { it.startsWith("alt|") }
        val keep = alt.takeLast(KEEP) + (days.filter { !it.startsWith("$day|") } + "$day|$id").takeLast(KEEP)
        return keep to (own - keep.toSet())
    }
    fun folderName(tree: Uri) = DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { "Speicher" }
}

/** Webadresse und Titel aus geteiltem Text. */
fun parseShared(text: String, subject: String): Pair<String, String> {
    var url = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE).find(text)?.value.orEmpty()
    val title = subject.ifBlank { text.replace(url, "") }.trim().lineSequence().first().trimEnd(' ', '(', '-', '–', ':', '|').take(80)
    // Satzzeichen am Ende gehören nicht dazu; „)“ nur, wenn sie keine Klammer in der Adresse schließt
    while (url.isNotEmpty() && (url.last() in ".,;" || url.last() == ')' && url.count { it == ')' } > url.count { it == '(' })) url = url.dropLast(1)
    return url to title
}
