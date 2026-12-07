package io.github.youngjae47.familyschedule

import org.json.JSONObject
import java.time.LocalDate

// 일정 계산 (안드로이드 화면과 상관없는 순수 로직 → PC에서도 시험할 수 있다)
// 웹앱의 js/recurrence.js, js/app.js(이번 주 요약)와 같은 규칙을 따른다.

data class Member(val id: String, val name: String, val color: Int)

val MEMBERS = listOf(
    Member("family", "가족", 0xFF2E9E6A.toInt()),
    Member("dad", "아빠", 0xFF3B74D6.toInt()),
    Member("mom", "엄마", 0xFFD6457A.toInt()),
    Member("suhyun", "수현", 0xFFE08A1E.toInt()),
)

fun memberOf(id: String): Member = MEMBERS.firstOrNull { it.id == id } ?: MEMBERS[0]

data class Event(
    val id: String,
    val title: String,
    val member: String,
    val start: String, // YYYY-MM-DD
    val end: String = "",
    val time: String = "", // HH:mm
    val repeat: String = "", // "" | daily | weekly | monthly | yearly
    val repeatDays: List<Int> = emptyList(), // 0(일) ~ 6(토)
    val repeatUntil: String = "",
    val exdates: List<String> = emptyList(),
)

/** 위젯 한 줄: 어느 날(daysFromToday일 뒤)의 어떤 일정 */
data class UpcomingItem(val date: LocalDate, val daysFromToday: Int, val event: Event)

/** java.time의 요일(월=1 … 일=7)을 웹앱과 같은 0(일) ~ 6(토)로 */
fun LocalDate.jsDow(): Int = dayOfWeek.value % 7

/** 이 일정이 date 날짜에 보여야 하나 (웹앱 occursOn과 같은 규칙) */
fun occursOn(e: Event, date: LocalDate): Boolean {
    val key = date.toString()
    if (e.repeat.isEmpty()) {
        val end = e.end.ifEmpty { e.start }
        return e.start <= key && key <= end
    }
    if (key < e.start) return false
    if (e.repeatUntil.isNotEmpty() && key > e.repeatUntil) return false
    if (key in e.exdates) return false
    val s = LocalDate.parse(e.start)
    return when (e.repeat) {
        "daily" -> true
        "weekly" -> (e.repeatDays.ifEmpty { listOf(s.jsDow()) }).contains(date.jsDow())
        "monthly" -> date.dayOfMonth == s.dayOfMonth // 31일처럼 없는 달은 건너뜀
        "yearly" -> date.monthValue == s.monthValue && date.dayOfMonth == s.dayOfMonth // 2월 29일은 윤년만
        else -> false
    }
}

/**
 * 오늘부터 days일 동안의 일정 목록.
 * 여러 날 일정은 처음 보이는 날에 한 번만, 반복 일정은 날마다 넣는다. 날짜 → 시간 → 제목 순.
 */
fun upcoming(events: List<Event>, today: LocalDate, days: Int = 7): List<UpcomingItem> {
    val seen = HashSet<String>()
    val out = ArrayList<UpcomingItem>()
    for (i in 0 until days) {
        val date = today.plusDays(i.toLong())
        events.filter { occursOn(it, date) }
            .sortedWith(compareBy<Event>({ it.time }, { it.title }))
            .forEach { e ->
                val key = if (e.repeat.isNotEmpty()) "${e.id}@$date" else e.id
                if (seen.add(key)) out.add(UpcomingItem(date, i, e))
            }
    }
    return out
}

/** "오늘", "내일", "D-3" */
fun ddayLabel(daysFromToday: Int): String = when (daysFromToday) {
    0 -> "오늘"
    1 -> "내일"
    else -> "D-$daysFromToday"
}

private val WEEKDAY = listOf("일", "월", "화", "수", "목", "금", "토")

/** "12월 7일(월)" */
fun shortDate(date: LocalDate): String = "${date.monthValue}월 ${date.dayOfMonth}일(${WEEKDAY[date.jsDow()]})"

/** 초대 링크 전체나 코드만 붙여넣어도 가족 코드를 뽑아낸다 (웹앱 normalizeCode와 같은 규칙) */
fun normalizeFamilyCode(input: String): String? {
    val text = input.trim()
    val fromLink = Regex("family=([a-z0-9]+)", RegexOption.IGNORE_CASE).find(text)?.groupValues?.get(1)
    val code = (fromLink ?: text).lowercase().replace(Regex("[^a-z0-9]"), "")
    return if (code.length in 20..64) code else null
}

// ---------- Firestore REST 응답 읽기 ----------

/** Firestore REST 목록 응답 한 쪽 → (일정들, 다음 쪽 토큰) */
fun parseFirestorePage(json: String): Pair<List<Event>, String?> {
    val root = JSONObject(json)
    val docs = root.optJSONArray("documents")
    val events = ArrayList<Event>()
    if (docs != null) {
        for (i in 0 until docs.length()) {
            val d = docs.getJSONObject(i)
            val id = d.getString("name").substringAfterLast('/')
            val f = d.optJSONObject("fields") ?: continue
            val start = f.str("start")
            val title = f.str("title")
            if (start.length != 10 || title.isEmpty()) continue // 모양이 이상한 문서는 건너뜀
            events.add(
                Event(
                    id = id,
                    title = title,
                    member = f.str("member").ifEmpty { "family" },
                    start = start,
                    end = f.str("end"),
                    time = f.str("time"),
                    repeat = f.str("repeat"),
                    repeatDays = f.list("repeatDays").mapNotNull { v ->
                        (v.optString("integerValue").toIntOrNull() ?: v.optDouble("doubleValue").takeIf { !it.isNaN() }?.toInt())
                    },
                    repeatUntil = f.str("repeatUntil"),
                    exdates = f.list("exdates").map { it.optString("stringValue") }.filter { it.isNotEmpty() },
                )
            )
        }
    }
    val next = root.optString("nextPageToken").ifEmpty { null }
    return events to next
}

private fun JSONObject.str(name: String): String =
    optJSONObject(name)?.optString("stringValue", "") ?: ""

private fun JSONObject.list(name: String): List<JSONObject> {
    val values = optJSONObject(name)?.optJSONObject("arrayValue")?.optJSONArray("values") ?: return emptyList()
    return (0 until values.length()).map { values.getJSONObject(it) }
}
