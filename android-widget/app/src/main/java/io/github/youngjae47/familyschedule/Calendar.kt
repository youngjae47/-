package io.github.youngjae47.familyschedule

import java.time.LocalDate
import java.time.ZonedDateTime

// 월 달력 계산 · 공휴일 (안드로이드와 상관없는 순수 로직)

// 공휴일 · 대체공휴일 (웹앱 js/holidays.js와 같은 데이터. 새해 공휴일이 발표되면 두 곳 모두 추가)
val HOLIDAYS: Map<String, String> = mapOf(
    "2026-01-01" to "신정",
    "2026-02-16" to "설날 연휴",
    "2026-02-17" to "설날",
    "2026-02-18" to "설날 연휴",
    "2026-03-01" to "삼일절",
    "2026-03-02" to "대체공휴일(삼일절)",
    "2026-05-01" to "노동절",
    "2026-05-05" to "어린이날",
    "2026-05-24" to "부처님오신날",
    "2026-05-25" to "대체공휴일(부처님오신날)",
    "2026-06-03" to "전국동시지방선거",
    "2026-06-06" to "현충일",
    "2026-07-17" to "제헌절",
    "2026-08-15" to "광복절",
    "2026-08-17" to "대체공휴일(광복절)",
    "2026-09-24" to "추석 연휴",
    "2026-09-25" to "추석",
    "2026-09-26" to "추석 연휴",
    "2026-10-03" to "개천절",
    "2026-10-05" to "대체공휴일(개천절)",
    "2026-10-09" to "한글날",
    "2026-12-25" to "성탄절",
    "2027-01-01" to "신정",
    "2027-02-06" to "설날 연휴",
    "2027-02-07" to "설날",
    "2027-02-08" to "설날 연휴",
    "2027-02-09" to "대체공휴일(설날)",
    "2027-03-01" to "삼일절",
    "2027-05-01" to "노동절",
    "2027-05-03" to "대체공휴일(노동절)",
    "2027-05-05" to "어린이날",
    "2027-05-13" to "부처님오신날",
    "2027-06-06" to "현충일",
    "2027-07-17" to "제헌절",
    "2027-07-19" to "대체공휴일(제헌절)",
    "2027-08-15" to "광복절",
    "2027-08-16" to "대체공휴일(광복절)",
    "2027-09-14" to "추석 연휴",
    "2027-09-15" to "추석",
    "2027-09-16" to "추석 연휴",
    "2027-10-03" to "개천절",
    "2027-10-04" to "대체공휴일(개천절)",
    "2027-10-09" to "한글날",
    "2027-10-11" to "대체공휴일(한글날)",
    "2027-12-25" to "성탄절",
    "2027-12-27" to "대체공휴일(성탄절)",
)

fun holidayOf(date: LocalDate): String? = HOLIDAYS[date.toString()]

/** now 다음에 오는 자정 (1970년부터 센 밀리초) */
fun nextMidnightMillis(now: ZonedDateTime): Long =
    now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()

/** 일요일부터 시작하는 달력 칸들 (앞뒤 달 날짜 포함, 필요한 주 수만큼: 4~6주) */
fun monthGrid(year: Int, month: Int): List<LocalDate> {
    val first = LocalDate.of(year, month, 1)
    val start = first.minusDays(first.jsDow().toLong())
    val weeks = (first.jsDow() + first.lengthOfMonth() + 6) / 7
    return (0 until weeks * 7).map { start.plusDays(it.toLong()) }
}

/** 그날 일정이 있는 사람들 (가족 · 아빠 · 엄마 · 수현 순서, 중복 없이) */
fun membersOn(events: List<Event>, date: LocalDate): List<Member> {
    val ids = events.filter { occursOn(it, date) }.map { it.member }.toSet()
    return MEMBERS.filter { it.id in ids }
}

/** 그날 보여줄 일정 (웹앱 달력 칸과 같은 순서: 시간 → 제목) */
fun eventsOnDay(events: List<Event>, date: LocalDate): List<Event> =
    events.filter { occursOn(it, date) }.sortedWith(compareBy<Event>({ it.time }, { it.title }))
