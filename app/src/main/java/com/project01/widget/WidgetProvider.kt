package com.project01.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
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
                val prefs = ctx.getSharedPreferences("w", Context.MODE_PRIVATE)
                var ev = prefs.getString("ev", "Open the app and set your feed URL") ?: ""
                var td = prefs.getString("td", "") ?: ""
                val url = prefs.getString("url", "") ?: ""
                if (url.isNotBlank()) try {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8000; c.readTimeout = 8000
                    val j = JSONObject(c.inputStream.bufferedReader().readText())
                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    val ea = j.optJSONArray("events")
                    val list = (0 until (ea?.length() ?: 0)).map { ea!!.getJSONObject(it) }
                        .filter { it.optString("date") >= today }
                        .sortedBy { it.optString("date") + it.optString("time") }.take(4)
                    ev = if (list.isEmpty()) "No upcoming events" else list.joinToString("\n") {
                        val d = it.optString("date").drop(5)
                        val t = it.optString("time")
                        "$d${if (t.isNotBlank()) " $t" else ""}  ${it.optString("title")}"
                    }
                    val ta = j.optJSONArray("todos")
                    val open = (0 until (ta?.length() ?: 0)).map { ta!!.getJSONObject(it) }
                        .filter { !it.optBoolean("done") }.take(6)
                    td = if (open.isEmpty()) "Nothing to do" else open.joinToString("\n") { "☐ " + it.optString("title") }
                    prefs.edit().putString("ev", ev).putString("td", td).apply()
                } catch (e: Exception) { ev += "\n(offline)" }

                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, WidgetProvider::class.java))
                val pi = PendingIntent.getBroadcast(
                    ctx, 0, Intent(ctx, WidgetProvider::class.java).setAction("REFRESH"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                for (id in ids) {
                    val rv = RemoteViews(ctx.packageName, R.layout.widget)
                    rv.setTextViewText(R.id.events, ev)
                    rv.setTextViewText(R.id.todos, td)
                    rv.setOnClickPendingIntent(R.id.root, pi)
                    mgr.updateAppWidget(id, rv)
                }
            }.start()
        }
    }
}
