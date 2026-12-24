package com.project01.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == "REFRESH") refresh(ctx)
    }

    companion object {
        fun refresh(ctx: Context) {
            Thread {
                val p = ctx.getSharedPreferences("w", Context.MODE_PRIVATE)
                val url = p.getString("url", "") ?: ""
                var offline = false
                if (url.isNotBlank()) try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    val raw = c.inputStream.bufferedReader().readText()
                    JSONObject(raw)
                    p.edit().putString("raw", raw).apply()
                } catch (e: Exception) { offline = true }
                render(ctx, p.getString("raw", null), url, offline)
            }.start()
        }

        private fun rid(ctx: Context, name: String) = ctx.resources.getIdentifier(name, "id", ctx.packageName)

        private fun render(ctx: Context, raw: String?, url: String, offline: Boolean) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WidgetProvider::class.java))
            if (ids.isEmpty()) return
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val startToday = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val todayStr = dayFmt.format(Date())
            val head = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
            rv.setTextViewText(R.id.dateTxt, if (offline) "$head · offline" else head)

            var events = listOf<JSONObject>()
            var allOpen = listOf<JSONObject>()
            if (raw != null) try {
                val j = JSONObject(raw)
                val ea = j.optJSONArray("events")
                val ta = j.optJSONArray("todos")
                events = (0 until (ea?.length() ?: 0)).map { ea!!.getJSONObject(it) }
                    .filter { it.optString("date") >= todayStr }
                    .sortedBy { it.optString("date") + it.optString("time") }.take(4)
                allOpen = (0 until (ta?.length() ?: 0)).map { ta!!.getJSONObject(it) }
                    .filter { !it.optBoolean("done") }
            } catch (e: Exception) {}

            rv.setTextViewText(R.id.eEmpty, if (raw == null) "Open the app and set your feed link" else "No upcoming events")
            rv.setViewVisibility(R.id.eEmpty, if (events.isEmpty()) View.VISIBLE else View.GONE)
            val md = SimpleDateFormat("MMM d", Locale.US)
            val t12 = SimpleDateFormat("h:mm a", Locale.US)
            val t24 = SimpleDateFormat("HH:mm", Locale.US)
            for (i in 1..4) {
                val e = events.getOrNull(i - 1)
                rv.setViewVisibility(rid(ctx, "e$i"), if (e == null) View.GONE else View.VISIBLE)
                if (e == null) continue
                val d = dayFmt.parse(e.optString("date"))!!
                val days = Math.round((d.time - startToday) / 86400000.0).toInt()
                val badge = when (days) { 0 -> "TODAY"; 1 -> "TMRW"; else -> md.format(d).uppercase() }
                val color = when (days) { 0 -> 0xFF1F9D55.toInt(); 1 -> 0xFFD9822B.toInt(); else -> 0xFF4F86F0.toInt() }
                val tm = e.optString("time")
                val time = try { if (tm.isBlank()) "" else t12.format(t24.parse(tm)!!) } catch (x: Exception) { tm }
                val rel = if (days > 1) "In $days days" else ""
                val sub = listOf(time, rel).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "All day" }
                rv.setTextViewText(rid(ctx, "b$i"), badge)
                rv.setTextColor(rid(ctx, "b$i"), color)
                rv.setTextViewText(rid(ctx, "t$i"), e.optString("title"))
                rv.setTextViewText(rid(ctx, "s$i"), sub)
            }

            rv.setTextViewText(R.id.cnt, "${allOpen.size} left")
            rv.setViewVisibility(R.id.dEmpty, if (allOpen.isEmpty()) View.VISIBLE else View.GONE)
            for (i in 1..6) {
                val t = allOpen.getOrNull(i - 1)
                rv.setViewVisibility(rid(ctx, "d$i"), if (t == null) View.GONE else View.VISIBLE)
                if (t != null) rv.setTextViewText(rid(ctx, "x$i"), t.optString("title"))
            }

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            rv.setOnClickPendingIntent(R.id.root, PendingIntent.getBroadcast(
                ctx, 0, Intent(ctx, WidgetProvider::class.java).setAction("REFRESH"), flags))
            if (url.isNotBlank()) try {
                val u = URL(url)
                rv.setOnClickPendingIntent(R.id.head, PendingIntent.getActivity(
                    ctx, 1, Intent(Intent.ACTION_VIEW, Uri.parse(u.protocol + "://" + u.host)), flags))
            } catch (e: Exception) {}
            for (wid in ids) mgr.updateAppWidget(wid, rv)
        }
    }
}
