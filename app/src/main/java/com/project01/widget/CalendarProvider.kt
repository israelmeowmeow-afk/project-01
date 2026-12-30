package com.project01.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class CalendarProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx)
        val pending = goAsync()
        WidgetProvider.refresh(ctx) { pending.finish() }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        val p = ctx.getSharedPreferences("w", Context.MODE_PRIVATE)
        when (intent.action) {
            "PREV" -> p.edit().putInt("offset", p.getInt("offset", 0) - 1).apply()
            "NEXT" -> p.edit().putInt("offset", p.getInt("offset", 0) + 1).apply()
            "PICK" -> p.edit().putString("picked", intent.data?.schemeSpecificPart).apply()
            else -> return
        }
        render(ctx)
    }

    companion object {
        private fun tap(ctx: Context, action: String, day: String = ""): PendingIntent {
            val i = Intent(ctx, CalendarProvider::class.java).setAction(action)
            if (day.isNotEmpty()) i.data = Uri.parse("day:$day")
            return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun row(ctx: Context, title: String, sub: String?): RemoteViews {
            val r = RemoteViews(ctx.packageName, R.layout.row)
            r.setViewVisibility(R.id.b, android.view.View.GONE)
            r.setTextViewText(R.id.t, title)
            r.setViewVisibility(R.id.s, if (sub == null) android.view.View.GONE else android.view.View.VISIBLE)
            if (sub != null) r.setTextViewText(R.id.s, sub)
            r.setOnClickFillInIntent(R.id.row, Intent())
            return r
        }

        fun render(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, CalendarProvider::class.java))
            if (ids.isEmpty()) return
            val p = ctx.getSharedPreferences("w", Context.MODE_PRIVATE)
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val today = fmt.format(Calendar.getInstance().time)
            val picked = p.getString("picked", null) ?: today
            val json = try { JSONObject(p.getString("raw", null) ?: "{}") } catch (e: Exception) { JSONObject() }
            val arr = json.optJSONArray("events")
            val events = (0 until (arr?.length() ?: 0)).mapNotNull { arr!!.optJSONObject(it) }

            val rv = RemoteViews(ctx.packageName, R.layout.calendar)
            val month = Calendar.getInstance().apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, p.getInt("offset", 0))
            }
            rv.setTextViewText(R.id.month, SimpleDateFormat("MMMM yyyy", Locale.US).format(month.time))
            rv.setOnClickPendingIntent(R.id.prev, tap(ctx, "PREV"))
            rv.setOnClickPendingIntent(R.id.next, tap(ctx, "NEXT"))

            rv.removeAllViews(R.id.grid)
            val names = RemoteViews(ctx.packageName, R.layout.week)
            for (n in listOf("Su", "Mo", "Tu", "We", "Th", "Fr", "Sa")) {
                val c = RemoteViews(ctx.packageName, R.layout.day)
                c.setTextViewText(R.id.day, n)
                names.addView(R.id.weekRow, c)
            }
            rv.addView(R.id.grid, names)

            val blank = month.get(Calendar.DAY_OF_WEEK) - 1
            val count = month.getActualMaximum(Calendar.DAY_OF_MONTH)
            for (w in 0 until (blank + count + 6) / 7) {
                val week = RemoteViews(ctx.packageName, R.layout.week)
                for (d in 0..6) {
                    val c = RemoteViews(ctx.packageName, R.layout.day)
                    val n = w * 7 + d - blank + 1
                    if (n in 1..count) {
                        val cal = month.clone() as Calendar
                        cal.set(Calendar.DAY_OF_MONTH, n)
                        val date = fmt.format(cal.time)
                        val has = events.any { it.optString("date") == date }
                        c.setTextViewText(R.id.day, if (has) "$n\n•" else "$n")
                        if (date == today) c.setTextColor(R.id.day, 0xFF1F9D55.toInt())
                        if (date == picked) c.setInt(R.id.day, "setBackgroundResource", R.drawable.badge)
                        c.setOnClickPendingIntent(R.id.day, tap(ctx, "PICK", date))
                    }
                    week.addView(R.id.weekRow, c)
                }
                rv.addView(R.id.grid, week)
            }

            val label = try { SimpleDateFormat("EEE, MMM d", Locale.US).format(fmt.parse(picked)!!) } catch (e: Exception) { picked }
            rv.setTextViewText(R.id.picked, label)

            if (Build.VERSION.SDK_INT >= 31) {
                val open = Intent(Intent.ACTION_VIEW, Uri.parse("https://magnificent-twilight-d3f650.netlify.app/"))
                    .setPackage("app.netlify.magnificent_twilight_d3f650.twa")
                rv.setPendingIntentTemplate(R.id.dayList, PendingIntent.getActivity(
                    ctx, 3, open, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1)
                val list = events.filter { it.optString("date") == picked }.sortedBy { it.optString("time") }
                if (list.isEmpty()) items.addItem(0L, row(ctx, "No events", null))
                list.forEachIndexed { i, e ->
                    items.addItem(i.toLong(), row(ctx, e.optString("title"), e.optString("time").ifBlank { "All day" }))
                }
                rv.setRemoteAdapter(R.id.dayList, items.build())
            }
            for (id in ids) mgr.updateAppWidget(id, rv)
        }
    }
}
