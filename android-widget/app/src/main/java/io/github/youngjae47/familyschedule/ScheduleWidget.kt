package io.github.youngjae47.familyschedule

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * 홈 화면 위젯: 오늘부터 7일 동안의 가족 일정
 * - 30분마다(안드로이드가 정한 간격) 그리고 ↻를 누르면 새로 받아온다.
 * - 위젯을 누르면 가족 달력 웹앱이 열린다. (가족 코드가 없으면 설정 화면)
 */
class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refreshInBackground(context, goAsync())
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // 위젯 크기를 바꾸면 받아 둔 일정으로 줄 수만 다시 맞춘다
        render(context, manager, intArrayOf(id))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            renderAll(context, refreshing = true)
            refreshInBackground(context, goAsync())
        }
    }

    companion object {
        const val ACTION_REFRESH = "io.github.youngjae47.familyschedule.REFRESH"
        private const val ROW_DP = 26
        private const val CHROME_DP = 56 // 머리줄 + 아래줄 + 여백

        private fun refreshInBackground(context: Context, pending: PendingResult?) {
            val app = context.applicationContext
            Thread {
                try {
                    ScheduleStore(app).refresh()
                    renderAll(app)
                } finally {
                    pending?.finish()
                }
            }.start()
        }

        /** 설정 화면 등 앱 안에서 위젯을 새로 그리게 한다 */
        fun renderAll(context: Context, refreshing: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
            render(context, manager, ids, refreshing)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray, refreshing: Boolean = false) {
            val store = ScheduleStore(context)
            for (id in ids) {
                manager.updateAppWidget(id, build(context, store, manager.getAppWidgetOptions(id), refreshing))
            }
        }

        private fun build(context: Context, store: ScheduleStore, options: Bundle?, refreshing: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val today = LocalDate.now()
            views.setTextViewText(R.id.today, shortDate(today))
            views.removeAllViews(R.id.list)
            views.setOnClickPendingIntent(R.id.refresh, refreshIntent(context))

            val code = store.familyCode
            if (code == null) {
                showMessage(views, "앱을 열어 가족 초대 링크를 붙여넣어 주세요.")
                views.setTextViewText(R.id.more, "")
                views.setTextViewText(R.id.status, "")
                views.setOnClickPendingIntent(R.id.root, openSettings(context))
                return views
            }
            views.setOnClickPendingIntent(R.id.root, openWeb(context))

            val items = upcoming(store.cachedEvents(), today, 7)
            val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
            val rows = if (heightDp > 0) ((heightDp - CHROME_DP) / ROW_DP).coerceIn(1, 12) else 4

            if (items.isEmpty()) {
                showMessage(views, if (store.lastUpdated == 0L) "일정을 받아오는 중이에요…" else "다가오는 7일 동안 일정이 없어요. 🙌")
            } else {
                views.setViewVisibility(R.id.message, View.GONE)
                items.take(rows).forEach { views.addView(R.id.list, row(context, it)) }
            }
            views.setTextViewText(R.id.more, if (items.size > rows) "+${items.size - rows}개 더" else "")

            val time = if (store.lastUpdated > 0) SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(store.lastUpdated)) else ""
            views.setTextViewText(
                R.id.status,
                when {
                    refreshing -> "새로 받는 중…"
                    store.lastError != null && time.isNotEmpty() -> "⚠ 연결 문제 · $time 기준"
                    store.lastError != null -> "⚠ ${store.lastError}"
                    else -> "$time 업데이트"
                }
            )
            return views
        }

        private fun showMessage(views: RemoteViews, text: String) {
            views.setViewVisibility(R.id.message, View.VISIBLE)
            views.setTextViewText(R.id.message, text)
        }

        private fun row(context: Context, item: UpcomingItem): RemoteViews {
            val r = RemoteViews(context.packageName, R.layout.widget_row)
            val isToday = item.daysFromToday == 0
            r.setTextViewText(R.id.dday, ddayLabel(item.daysFromToday))
            r.setInt(R.id.dday, "setBackgroundResource", if (isToday) R.drawable.dday_today_bg else R.drawable.dday_bg)
            r.setTextColor(R.id.dday, if (isToday) 0xFFFFFFFF.toInt() else 0xFF77726B.toInt())
            r.setInt(R.id.dot, "setColorFilter", memberOf(item.event.member).color)
            if (item.event.time.isEmpty()) {
                r.setViewVisibility(R.id.time, View.GONE)
            } else {
                r.setViewVisibility(R.id.time, View.VISIBLE)
                r.setTextViewText(R.id.time, item.event.time)
            }
            r.setTextViewText(R.id.title, item.event.title)
            r.setTextViewText(R.id.date, "${item.date.monthValue}/${item.date.dayOfMonth}")
            return r
        }

        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private fun refreshIntent(context: Context): PendingIntent {
            val intent = Intent(context, ScheduleWidget::class.java).setAction(ACTION_REFRESH)
            return PendingIntent.getBroadcast(context, 1, intent, FLAGS)
        }

        private fun openWeb(context: Context): PendingIntent {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Config.WEB_URL))
            return PendingIntent.getActivity(context, 2, intent, FLAGS)
        }

        private fun openSettings(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
            return PendingIntent.getActivity(context, 3, intent, FLAGS)
        }
    }
}
