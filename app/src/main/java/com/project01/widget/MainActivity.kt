package com.project01.widget

import android.app.Activity
import android.os.Bundle
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val prefs = getSharedPreferences("w", MODE_PRIVATE)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        l.addView(TextView(this).apply {
            text = "Paste your feed URL (JSON with events and todos), save, then long-press your home screen and add the Project 0.1 widget. Tap the widget to refresh."
        })
        val et = EditText(this).apply { hint = "https://your-site.netlify.app/.netlify/functions/feed"; setText(prefs.getString("url", "")) }
        l.addView(et)
        l.addView(Button(this).apply {
            text = "Save and refresh"
            setOnClickListener {
                prefs.edit().putString("url", et.text.toString().trim()).apply()
                WidgetProvider.refresh(this@MainActivity)
                Toast.makeText(this@MainActivity, "Saved", Toast.LENGTH_SHORT).show()
            }
        })
        setContentView(l)
    }
}
