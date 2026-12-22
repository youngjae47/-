package io.github.youngjae47.familyschedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZonedDateTime

class CalendarTest {
    private fun midnightAfter(now: String): String {
        val t = ZonedDateTime.parse(now)
        return java.time.Instant.ofEpochMilli(nextMidnightMillis(t)).atZone(t.zone).toLocalDateTime().toString()
    }

    @Test fun 다음_자정() {
        assertEquals("2026-12-23T00:00", midnightAfter("2026-12-22T09:55:00+09:00[Asia/Seoul]"))
        assertEquals("2027-01-01T00:00", midnightAfter("2026-12-31T23:59:59+09:00[Asia/Seoul]"))
        // 딱 자정이면 그다음 자정 (같은 시각에 되풀이하지 않게)
        assertEquals("2026-12-24T00:00", midnightAfter("2026-12-23T00:00:00+09:00[Asia/Seoul]"))
    }

    @Test fun 달력_2026년_12월은_5주() {
        val grid = monthGrid(2026, 12)
        assertEquals(35, grid.size)
        assertEquals(LocalDate.parse("2026-11-29"), grid.first()) // 12/1(화) 앞 일요일
        assertEquals(LocalDate.parse("2027-01-02"), grid.last())
    }

    @Test fun 달력_2026년_8월은_6주() {
        val grid = monthGrid(2026, 8) // 8/1이 토요일, 31일
        assertEquals(42, grid.size)
        assertEquals(LocalDate.parse("2026-07-26"), grid.first())
    }

    @Test fun 달력_2026년_2월은_4주() {
        val grid = monthGrid(2026, 2) // 2/1이 일요일, 28일
        assertEquals(28, grid.size)
        assertEquals(LocalDate.parse("2026-02-01"), grid.first())
        assertEquals(LocalDate.parse("2026-02-28"), grid.last())
    }

    @Test fun 날짜마다_일정_있는_사람() {
        val events = listOf(
            Event("p", "수현 피아노", "suhyun", "2026-12-01", repeat = "weekly", repeatDays = listOf(2, 4)),
            Event("h", "엄마 병원", "mom", "2026-12-08"),
            Event("t", "가족 여행", "family", "2026-12-07", end = "2026-12-09"),
            Event("h2", "엄마 약속", "mom", "2026-12-08"),
        )
        assertEquals(listOf("family", "mom", "suhyun"), membersOn(events, LocalDate.parse("2026-12-08")).map { it.id })
        assertEquals(listOf("family"), membersOn(events, LocalDate.parse("2026-12-07")).map { it.id })
        assertEquals(emptyList<String>(), membersOn(events, LocalDate.parse("2026-12-12")).map { it.id })
    }

    @Test fun 공휴일() {
        assertEquals("성탄절", holidayOf(LocalDate.parse("2026-12-25")))
        assertEquals("추석", holidayOf(LocalDate.parse("2026-09-25")))
        assertEquals("대체공휴일(설날)", holidayOf(LocalDate.parse("2027-02-09")))
        assertEquals("노동절", holidayOf(LocalDate.parse("2026-05-01")))
        assertNull(holidayOf(LocalDate.parse("2026-05-04"))) // 5/1이 금요일이라 대체공휴일 없음
        assertNull(holidayOf(LocalDate.parse("2026-12-24")))
    }

    @Test fun 날짜_칸_일정_순서() {
        val events = listOf(
            Event("a", "저녁 외식", "family", "2026-12-08", time = "18:00"),
            Event("b", "엄마 병원", "mom", "2026-12-08"),
            Event("c", "수현 피아노", "suhyun", "2026-12-01", time = "16:00", repeat = "weekly", repeatDays = listOf(2)),
        )
        assertEquals(listOf("엄마 병원", "수현 피아노", "저녁 외식"), eventsOnDay(events, LocalDate.parse("2026-12-08")).map { it.title })
    }
}
