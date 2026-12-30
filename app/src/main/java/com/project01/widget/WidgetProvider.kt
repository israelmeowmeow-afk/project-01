package com.project01.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = update(ctx)
    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == "REFRESH") update(ctx)
    }

    private fun update(ctx: Context) {
        val pending = goAsync()
        refresh(ctx) { pending.finish() }
    }

    companion object {
        private const val APP_URL = "https://magnificent-twilight-d3f650.netlify.app/"
        private const val APP_PKG = "app.netlify.magnificent_twilight_d3f650.twa"

        fun refresh(ctx: Context, done: (() -> Unit)? = null) {
            Thread {
                try {
                    val p = ctx.getSharedPreferences("w", Context.MODE_PRIVATE)
                    val url = p.getString("url", "") ?: ""
                    var offline = false
                    if (url.isNotBlank()) try {
                        val c = URL(url).openConnection() as HttpURLConnection
                        c.connectTimeout = 4000; c.readTimeout = 4000
                        val raw = c.inputStream.bufferedReader().readText()
                        JSONObject(raw)
                        p.edit().putString("raw", raw).apply()
                    } catch (e: Exception) { offline = true }
                    render(ctx, p.getString("raw", null), offline)
                } finally { done?.invoke() }
            }.start()
        }

        private fun row(ctx: Context, badge: String?, title: String, sub: String?): RemoteViews {
            val r = RemoteViews(ctx.packageName, R.layout.row)
            r.setViewVisibility(R.id.b, if (badge == null) View.GONE else View.VISIBLE)
            if (badge != null) r.setTextViewText(R.id.b, badge)
            r.setTextViewText(R.id.t, title)
            r.setViewVisibility(R.id.s, if (sub == null) View.GONE else View.VISIBLE)
            if (sub != null) r.setTextViewText(R.id.s, sub)
            r.setOnClickFillInIntent(R.id.row, Intent())
            return r
        }

        private fun rows(ctx: Context, raw: String?): List<RemoteViews> {
            if (raw == null) return listOf(row(ctx, null, "Open the widget app and set your feed link", null))
            val out = mutableListOf<RemoteViews>()
            val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val today = dayFmt.format(Date())
            val j = try { JSONObject(raw) } catch (e: Exception) { JSONObject() }
            val ea = j.optJSONArray("events")
            val ta = j.optJSONArray("todos")
            val events = (0 until (ea?.length() ?: 0)).mapNotNull { ea!!.optJSONObject(it) }
                .filter { it.optString("date") >= today }
                .sortedBy { it.optString("date") + it.optString("time") }.take(30)
            val todos = (0 until (ta?.length() ?: 0)).mapNotNull { ta!!.optJSONObject(it) }
                .filter { !it.optBoolean("done") }.take(30)

            out.add(row(ctx, null, "📅 UPCOMING", null))
            if (events.isEmpty()) out.add(row(ctx, null, "No upcoming events", null))
            for (e in events) {
                val date = e.optString("date")
                val badge = if (date == today) "TODAY" else try {
                    SimpleDateFormat("MMM d", Locale.US).format(dayFmt.parse(date)!!)
                } catch (x: Exception) { date }
                val time = e.optString("time").ifBlank { "All day" }
                out.add(row(ctx, badge, e.optString("title"), time))
            }
            out.add(row(ctx, null, "✅ TO DO (${todos.size})", null))
            if (todos.isEmpty()) out.add(row(ctx, null, "Nothing to do", null))
            for (t in todos) out.add(row(ctx, null, "○  " + t.optString("title"), null))
            return out
        }

        private fun render(ctx: Context, raw: String?, offline: Boolean) {
            CalendarProvider.render(ctx)
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, WidgetProvider::class.java))
            if (ids.isEmpty()) return
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            val head = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
            rv.setTextViewText(R.id.dateTxt, if (offline) "$head · offline" else head)

            val open = Intent(Intent.ACTION_VIEW, Uri.parse(APP_URL)).setPackage(APP_PKG)
            rv.setOnClickPendingIntent(R.id.head, PendingIntent.getActivity(
                ctx, 1, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            rv.setOnClickPendingIntent(R.id.refresh, PendingIntent.getBroadcast(
                ctx, 0, Intent(ctx, WidgetProvider::class.java).setAction("REFRESH"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))

            if (Build.VERSION.SDK_INT >= 31) {
                val mutable = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                rv.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(ctx, 2, open, mutable))
                val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1)
                rows(ctx, raw).forEachIndexed { i, r -> items.addItem(i.toLong(), r) }
                rv.setRemoteAdapter(R.id.list, items.build())
            }
            for (wid in ids) mgr.updateAppWidget(wid, rv)
        }
    }
}
