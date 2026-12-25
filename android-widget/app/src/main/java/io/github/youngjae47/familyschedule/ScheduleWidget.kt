package io.github.youngjae47.familyschedule

import android.app.AlarmManager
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
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/**
 * 홈 화면 위젯: 오늘부터 7일 동안의 가족 일정
 * - 30분마다(안드로이드가 정한 간격) 그리고 ↻를 누르면 새로 받아온다.
 * - 자정이 지나면 오늘 표시를 다음 날로 옮기고 새로 받아온다.
 * - 위젯을 누르면 가족 달력 웹앱이 열린다. (가족 코드가 없으면 설정 화면)
 */
class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        scheduleMidnight(context)
        refreshInBackground(context, goAsync())
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // 위젯 크기를 바꾸면 받아 둔 일정으로 줄 수만 다시 맞춘다
        render(context, manager, intArrayOf(id))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                renderAll(context, refreshing = true)
                refreshInBackground(context, goAsync())
            }
            // 자정이 지났거나, 휴대폰 시각 · 시간대가 바뀌었을 때
            ACTION_MIDNIGHT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                scheduleMidnight(context) // 다음 자정 예약
                renderAll(context) // 인터넷이 느려도 날짜부터 바로 바꾼다
                refreshInBackground(context, goAsync())
            }
            ACTION_MONTH -> {
                // 달력 ‹ › : 달 옮기기, 달 이름 누르기: 이번 달로
                val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
                if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val store = ScheduleStore(context)
                val delta = intent.getIntExtra(EXTRA_DELTA, 0)
                store.setMonthOffset(id, if (delta == 0) 0 else store.monthOffset(id) + delta)
                render(context, AppWidgetManager.getInstance(context), intArrayOf(id))
            }
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val store = ScheduleStore(context)
        ids.forEach { store.setMonthOffset(it, 0) }
    }

    /** 마지막 위젯을 치우면 자정 예약도 지운다 */
    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(midnightIntent(context))
    }

    companion object {
        const val ACTION_REFRESH = "io.github.youngjae47.familyschedule.REFRESH"
        const val ACTION_MONTH = "io.github.youngjae47.familyschedule.MONTH"
        private const val ACTION_MIDNIGHT = "io.github.youngjae47.familyschedule.MIDNIGHT"
        private const val MIDNIGHT_WINDOW_MS = 10 * 60_000L // 안드로이드 12부터 허용하는 가장 짧은 여유
        private const val EXTRA_DELTA = "delta"
        private const val ROW_DP = 26
        private const val CHROME_DP = 56 // 머리줄 + 아래줄 + 여백
        private const val WEEK_DP = 27 // 달력 한 주
        private const val WEEKDAYS_DP = 41 // 색인 줄 + 요일 머리 + 구분선
        private const val FULL_CHROME_DP = 102 // 큰 달력: 머리줄 + 색인 줄 + 요일 + 아래 업데이트 시각 + 여백
        private const val FULL_MIN_CELL_DP = 44 // 날짜 칸이 이만큼 높으면 앱처럼 일정 이름을 넣는다
        private const val PILL_DP = 15
        private const val LARGE_MIN_CELL_DP = 80 // 날짜 칸이 이만큼 높으면 막대 · 숫자를 키운다
        private const val LARGE_PILL_DP = 19
        private const val LARGE_DAY_DP = 24 // 큰 날짜 숫자 줄
        private const val LARGE_TEXT_DP = 11.0 // 큰 막대 글자 크기
        private const val FULL_SIDE_PADDING_DP = 16 // 큰 위젯 좌우 여백
        private const val PILL_SIDE_DP = 6 // 칸 좌우 여백 + 막대 왼쪽 여백

        private fun refreshInBackground(context: Context, pending: PendingResult?) {
            val app = context.applicationContext
            Thread {
                try {
                    val store = ScheduleStore(app)
                    val again = !store.refresh() && store.lastErrorWasNetwork
                    renderAll(app) // 날짜 · 버튼 · ⚠ 표시부터 바꾸고, 다시 받기는 그다음에 예약한다
                    if (again) RefreshJob.schedule(app)
                } finally {
                    pending?.finish()
                }
            }.start()
        }

        /**
         * 다음 자정에 위젯을 새로 그리도록 예약한다. (다시 부르면 앞의 예약을 덮어쓴다)
         * 자는 휴대폰을 깨우지는 않는다. 화면이 꺼져 있었다면 다음에 휴대폰이 깨어날 때 바뀐다.
         */
        fun scheduleMidnight(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            if (manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java)).isEmpty()) return
            context.getSystemService(AlarmManager::class.java)?.setWindow(
                AlarmManager.RTC, nextMidnightMillis(ZonedDateTime.now()), MIDNIGHT_WINDOW_MS, midnightIntent(context)
            )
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
                manager.updateAppWidget(id, build(context, store, id, manager.getAppWidgetOptions(id), refreshing))
            }
        }

        private fun build(context: Context, store: ScheduleStore, id: Int, options: Bundle?, refreshing: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget)
            val today = LocalDate.now()
            views.setTextViewText(R.id.today, shortDate(today))
            views.removeAllViews(R.id.list)
            views.removeAllViews(R.id.weeks)
            views.setOnClickPendingIntent(R.id.refresh, refreshIntent(context))

            val code = store.familyCode
            if (code == null) {
                views.setViewVisibility(R.id.calendar, View.GONE)
                showMessage(views, "앱을 열어 가족 초대 링크를 붙여넣어 주세요.")
                views.setTextViewText(R.id.more, "")
                views.setTextViewText(R.id.status, "")
                views.setOnClickPendingIntent(R.id.root, openSettings(context))
                return views
            }
            views.setOnClickPendingIntent(R.id.root, openWeb(context))

            val events = store.cachedEvents()
            val items = upcoming(events, today, 7)

            // 위젯 크기에 따라: 크면 달력 + 목록, 중간이면 달력만, 작으면 목록만
            val month = today.withDayOfMonth(1).plusMonths(store.monthOffset(id).toLong())
            val grid = monthGrid(month.year, month.monthValue)
            val calendarDp = WEEKDAYS_DP + (grid.size / 7) * WEEK_DP
            val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0

            // 아주 크면 앱 달력과 같은 모양 (날짜 칸마다 일정 이름)
            val fullCellDp = if (heightDp > 0) (heightDp - FULL_CHROME_DP) / (grid.size / 7) else 0
            if (fullCellDp >= FULL_MIN_CELL_DP) {
                val widthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
                return buildFull(context, store, id, month, grid, today, events, fullCellDp, widthDp, refreshing)
            }
            val showCalendar = heightDp >= CHROME_DP + calendarDp
            val listDp = heightDp - CHROME_DP - (if (showCalendar) calendarDp else 0)
            val rows = when {
                heightDp <= 0 -> 4
                showCalendar -> (listDp / ROW_DP).coerceIn(0, 12)
                else -> (listDp / ROW_DP).coerceIn(1, 12)
            }

            if (showCalendar) {
                views.setViewVisibility(R.id.calendar, View.VISIBLE)
                views.setViewVisibility(R.id.title, View.GONE) // 달 이름 · ‹ › 자리를 위해
                views.setTextColor(R.id.today, 0xFF24221F.toInt())
                views.setTextViewTextSize(R.id.today, android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
                views.setViewVisibility(R.id.calendarDivider, if (rows > 0) View.VISIBLE else View.GONE)
                views.setViewVisibility(R.id.prev, View.VISIBLE)
                views.setViewVisibility(R.id.next, View.VISIBLE)
                views.setTextViewText(R.id.today, monthLabel(month))
                views.setViewVisibility(R.id.legend, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.prev, monthIntent(context, id, -1))
                views.setOnClickPendingIntent(R.id.next, monthIntent(context, id, +1))
                views.setOnClickPendingIntent(R.id.today, monthIntent(context, id, 0))
                grid.chunked(7).forEach { week ->
                    val w = RemoteViews(context.packageName, R.layout.widget_week)
                    week.forEach { date -> w.addView(R.id.week, dayCell(context, date, month.monthValue, today, events)) }
                    views.addView(R.id.weeks, w)
                }
            } else {
                views.setViewVisibility(R.id.calendar, View.GONE)
                views.setViewVisibility(R.id.title, View.VISIBLE)
                views.setViewVisibility(R.id.legend, View.GONE)
                views.setViewVisibility(R.id.prev, View.GONE)
                views.setViewVisibility(R.id.next, View.GONE)
            }

            views.setViewVisibility(R.id.list, if (rows > 0) View.VISIBLE else View.GONE)
            if (rows == 0) {
                views.setViewVisibility(R.id.message, View.GONE)
            } else if (items.isEmpty()) {
                showMessage(views, if (store.lastUpdated == 0L) "일정을 받아오는 중이에요…" else "다가오는 7일 동안 일정이 없어요. 🙌")
            } else {
                views.setViewVisibility(R.id.message, View.GONE)
                items.take(rows).forEach { views.addView(R.id.list, row(context, it)) }
            }
            views.setTextViewText(R.id.more, if (rows > 0 && items.size > rows) "+${items.size - rows}개 더" else "")

            views.setTextViewText(R.id.status, statusText(store, refreshing))
            return views
        }

        /** "2026년 12월" */
        private fun monthLabel(month: LocalDate): String = "${month.year}년 ${month.monthValue}월"

        private fun statusText(store: ScheduleStore, refreshing: Boolean, short: Boolean = false): String {
            val time = if (store.lastUpdated > 0) SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(store.lastUpdated)) else ""
            return when {
                refreshing -> "새로 받는 중…"
                store.lastError != null && time.isNotEmpty() -> if (short) "⚠ $time" else "⚠ 연결 문제 · $time 기준"
                store.lastError != null -> "⚠ ${store.lastError}"
                time.isEmpty() -> ""
                else -> if (short) time else "$time 업데이트"
            }
        }

        /** 큰 위젯: 앱 달력처럼 날짜 칸마다 일정 이름 막대. 주마다 높이를 똑같이 나눠 가진다. */
        private fun buildFull(
            context: Context, store: ScheduleStore, id: Int, month: LocalDate, grid: List<LocalDate>,
            today: LocalDate, events: List<Event>, cellDp: Int, widthDp: Int, refreshing: Boolean,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_full)
            views.setTextViewText(R.id.today, monthLabel(month))
            views.setTextViewText(R.id.status, statusText(store, refreshing))
            views.setOnClickPendingIntent(R.id.root, openWeb(context))
            views.setOnClickPendingIntent(R.id.refresh, refreshIntent(context))
            views.setOnClickPendingIntent(R.id.prev, monthIntent(context, id, -1))
            views.setOnClickPendingIntent(R.id.next, monthIntent(context, id, +1))
            views.setOnClickPendingIntent(R.id.today, monthIntent(context, id, 0))
            views.removeAllViews(R.id.weeks)

            // 칸이 아주 크면 (휴대폰 화면을 거의 채울 때) 막대 · 날짜 숫자를 키운다
            val large = cellDp >= LARGE_MIN_CELL_DP
            val slots = if (large) {
                ((cellDp - LARGE_DAY_DP) / LARGE_PILL_DP).coerceIn(1, 6)
            } else {
                ((cellDp - 20) / PILL_DP).coerceIn(1, 6)
            } // 칸 하나에 넣을 막대 수
            grid.chunked(7).forEach { week ->
                val w = RemoteViews(context.packageName, R.layout.widget_week_full)
                week.forEach { date ->
                    w.addView(R.id.week, fullDayCell(context, date, month.monthValue, today, events, slots, large, cellDp, widthDp))
                }
                views.addView(R.id.weeks, w)
            }
            if (store.lastUpdated == 0L) {
                views.setViewVisibility(R.id.message, View.VISIBLE)
                views.setTextViewText(R.id.message, "일정을 받아오는 중이에요…")
            }
            return views
        }

        private fun pillBackground(member: String): Int = when (member) {
            "dad" -> R.drawable.pill_dad
            "mom" -> R.drawable.pill_mom
            "suhyun" -> R.drawable.pill_suhyun
            else -> R.drawable.pill_family
        }

        private fun fullDayCell(
            context: Context, date: LocalDate, month: Int, today: LocalDate, events: List<Event>, slots: Int,
            large: Boolean = false, cellDp: Int = 0, widthDp: Int = 0,
        ): RemoteViews {
            val c = RemoteViews(context.packageName, if (large) R.layout.widget_day_full_large else R.layout.widget_day_full)
            val pillLayout = if (large) R.layout.widget_pill_large else R.layout.widget_pill
            val inMonth = date.monthValue == month
            val isToday = date == today
            val holiday = holidayOf(date)
            c.setTextViewText(R.id.day, date.dayOfMonth.toString())
            val color = when {
                isToday -> 0xFFFFFFFF.toInt()
                date.jsDow() == 0 || holiday != null -> 0xFFD23C3C.toInt()
                date.jsDow() == 6 -> 0xFF3466C2.toInt()
                else -> 0xFF24221F.toInt()
            }
            c.setTextColor(R.id.day, if (inMonth || isToday) color else (color and 0x00FFFFFF) or 0x66000000)
            when {
                isToday -> {
                    c.setInt(R.id.cell, "setBackgroundResource", R.drawable.cell_today_bg)
                    c.setInt(R.id.day, "setBackgroundResource", R.drawable.today_bg)
                }
                !inMonth -> c.setInt(R.id.cell, "setBackgroundResource", R.drawable.cell_other_bg)
            }
            if (!inMonth) return c // 앞뒤 달은 숫자만 (흐리게)

            // 공휴일 이름도 한 칸을 쓴다
            val labels = ArrayList<Pair<String, Int?>>() // (글자, 사람 색 막대 or null=글자만)
            if (holiday != null) labels.add(holiday to null)
            eventsOnDay(events, date).forEach { labels.add(it.title to pillBackground(it.member)) }
            val shown = if (large) {
                // 큰 칸: 이름이 길면 두 줄로 접히니 실제 높이로 몇 개 넣을지 센다
                val pillTextDp = (widthDp - FULL_SIDE_PADDING_DP) / 7.0 - PILL_SIDE_DP
                labels.take(PillFit.count(labels.map { it.first }, cellDp - LARGE_DAY_DP, pillTextDp, LARGE_TEXT_DP))
            } else if (labels.size > slots) {
                labels.take(slots - 1)
            } else {
                labels
            }
            shown.forEach { (text, bg) ->
                val p = RemoteViews(context.packageName, pillLayout)
                p.setTextViewText(R.id.pill, text)
                if (bg != null) {
                    p.setInt(R.id.pill, "setBackgroundResource", bg)
                } else {
                    p.setInt(R.id.pill, "setBackgroundResource", R.drawable.pill_more)
                    p.setTextColor(R.id.pill, 0xFFD23C3C.toInt())
                }
                c.addView(R.id.pills, p)
            }
            if (labels.size > shown.size) {
                val more = RemoteViews(context.packageName, pillLayout)
                more.setTextViewText(R.id.pill, "+${labels.size - shown.size}")
                more.setInt(R.id.pill, "setBackgroundResource", R.drawable.pill_more)
                more.setTextColor(R.id.pill, 0xFF77726B.toInt())
                c.addView(R.id.pills, more)
            }
            return c
        }

        private fun showMessage(views: RemoteViews, text: String) {
            views.setViewVisibility(R.id.message, View.VISIBLE)
            views.setTextViewText(R.id.message, text)
        }

        private val DOT_IDS = intArrayOf(R.id.d1, R.id.d2, R.id.d3, R.id.d4)

        /** 달력 날짜 칸: 숫자(오늘은 초록 동그라미, 일요일 · 공휴일 빨강, 토요일 파랑) + 일정 있는 사람 색 점 */
        private fun dayCell(context: Context, date: LocalDate, month: Int, today: LocalDate, events: List<Event>): RemoteViews {
            val c = RemoteViews(context.packageName, R.layout.widget_day)
            val inMonth = date.monthValue == month
            val isToday = date == today
            c.setTextViewText(R.id.day, date.dayOfMonth.toString())
            val color = when {
                isToday -> 0xFFFFFFFF.toInt()
                date.jsDow() == 0 || holidayOf(date) != null -> 0xFFD23C3C.toInt()
                date.jsDow() == 6 -> 0xFF3466C2.toInt()
                else -> 0xFF24221F.toInt()
            }
            c.setTextColor(R.id.day, if (inMonth || isToday) color else (color and 0x00FFFFFF) or 0x55000000)
            if (isToday) c.setInt(R.id.day, "setBackgroundResource", R.drawable.today_bg)
            if (inMonth) {
                membersOn(events, date).take(DOT_IDS.size).forEachIndexed { i, m ->
                    c.setViewVisibility(DOT_IDS[i], View.VISIBLE)
                    c.setInt(DOT_IDS[i], "setColorFilter", m.color)
                }
            }
            return c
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

        private fun midnightIntent(context: Context): PendingIntent {
            val intent = Intent(context, ScheduleWidget::class.java).setAction(ACTION_MIDNIGHT)
            return PendingIntent.getBroadcast(context, 4, intent, FLAGS)
        }

        private fun monthIntent(context: Context, id: Int, delta: Int): PendingIntent {
            val intent = Intent(context, ScheduleWidget::class.java)
                .setAction(ACTION_MONTH)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(EXTRA_DELTA, delta)
            // 위젯 · 버튼마다 다른 번호를 써야 PendingIntent가 섞이지 않는다
            return PendingIntent.getBroadcast(context, 100 + id * 3 + (delta + 1), intent, FLAGS)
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
