package com.example.hsrgacha

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject

class HsrWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(context, mgr, it) }
    }

    companion object {
        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, HsrWidget::class.java))
            ids.forEach { draw(context, mgr, it) }
        }

        private fun draw(context: Context, mgr: AppWidgetManager, id: Int) {
            var j = 0
            var p = 0
            var s = 0
            var date = ""
            try {
                val t = context.getSharedPreferences("hsr", Context.MODE_PRIVATE).getString("data", null)
                val a = if (t != null) JSONObject(t).optJSONArray("snaps") else null
                if (a != null) {
                    for (i in 0 until a.length()) {
                        val o = a.getJSONObject(i)
                        if (o.getString("d") >= date) {
                            date = o.getString("d")
                            j = o.getInt("j")
                            p = o.getInt("p")
                            s = o.getInt("s")
                        }
                    }
                }
            } catch (e: Exception) {
            }
            val base = Math.floorDiv(j, 160)
            val v = RemoteViews(context.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_lim, "${base + s}回")
            v.setTextViewText(R.id.w_std, "恒常 ${base + p}回")
            v.setTextViewText(R.id.w_j, "$j")
            v.setTextViewText(R.id.w_s, "$s")
            v.setTextViewText(R.id.w_date, if (date.isEmpty()) "記録なし" else "最終記録 $date")
            WidgetBg.render(context)?.let { v.setImageViewBitmap(R.id.w_bg, it) }
            val pi = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            v.setOnClickPendingIntent(R.id.w_root, pi)
            mgr.updateAppWidget(id, v)
        }
    }
}
