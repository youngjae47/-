package io.github.youngjae47.familyschedule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ScheduleTest {
    private fun days(e: Event, from: String, to: String): List<String> {
        val out = ArrayList<String>()
        var d = LocalDate.parse(from)
        while (d <= LocalDate.parse(to)) {
            if (occursOn(e, d)) out.add(d.toString())
            d = d.plusDays(1)
        }
        return out
    }

    private val piano = Event("p", "수현 피아노", "suhyun", "2026-11-17", time = "16:00", repeat = "weekly", repeatDays = listOf(2, 4))

    @Test fun 일반_하루() = assertEquals(listOf("2026-11-17"), days(Event("a", "x", "dad", "2026-11-17"), "2026-11-15", "2026-11-20"))

    @Test fun 일반_여러_날() = assertEquals(
        listOf("2026-11-17", "2026-11-18", "2026-11-19"),
        days(Event("a", "x", "dad", "2026-11-17", end = "2026-11-19"), "2026-11-15", "2026-11-20"),
    )

    @Test fun 매일_끝나는_날() = assertEquals(
        listOf("2026-11-17", "2026-11-18", "2026-11-19"),
        days(Event("a", "x", "dad", "2026-11-17", repeat = "daily", repeatUntil = "2026-11-19"), "2026-11-15", "2026-11-22"),
    )

    @Test fun 매주_화목() = assertEquals(
        listOf("2026-11-17", "2026-11-19", "2026-11-24", "2026-11-26"),
        days(piano, "2026-11-15", "2026-11-30"),
    )

    @Test fun 매주_요일_비면_시작_요일() = assertEquals(
        listOf("2026-11-18", "2026-11-25", "2026-12-02"),
        days(Event("a", "x", "dad", "2026-11-18", repeat = "weekly"), "2026-11-15", "2026-12-03"),
    )

    @Test fun 빠진_날() = assertEquals(listOf("2026-11-17"), days(piano.copy(exdates = listOf("2026-11-19")), "2026-11-15", "2026-11-21"))

    @Test fun 매월_31일은_없는_달_건너뜀() = assertEquals(
        listOf("2026-01-31", "2026-03-31", "2026-05-31"),
        days(Event("a", "x", "dad", "2026-01-31", repeat = "monthly"), "2026-01-01", "2026-05-31"),
    )

    @Test fun 매년_2월_29일은_윤년만() = assertEquals(
        listOf("2028-02-29"),
        days(Event("a", "x", "mom", "2024-02-29", repeat = "yearly"), "2025-01-01", "2028-12-31"),
    )

    @Test fun 다가오는_7일() {
        val events = listOf(
            piano,
            Event("h", "엄마 병원", "mom", "2026-11-18"),
            Event("t", "가족 여행", "family", "2026-11-20", end = "2026-11-22"),
            Event("d", "아빠 회식", "dad", "2026-11-24"), // 7일 뒤 → 빠짐
            Event("o", "지난 여행", "family", "2026-11-10", end = "2026-11-17"), // 오늘 끝나는 여러 날 일정
        )
        val got = upcoming(events, LocalDate.parse("2026-11-17")).map { "${ddayLabel(it.daysFromToday)}|${it.event.time}|${it.event.title}" }
        assertEquals(
            listOf("오늘||지난 여행", "오늘|16:00|수현 피아노", "내일||엄마 병원", "D-2|16:00|수현 피아노", "D-3||가족 여행"),
            got,
        )
    }

    @Test fun 날짜_표시() = assertEquals("12월 7일(월)", shortDate(LocalDate.parse("2026-12-07")))

    @Test fun 가족_코드() {
        assertEquals("abcdefghjkmnpqrstuvwxyz23", normalizeFamilyCode("https://youngjae47.github.io/-/#family=abcdefghjkmnpqrstuvwxyz23"))
        assertEquals("abcdefghjkmnpqrstuvwxyz23", normalizeFamilyCode("  ABCDEFGHJKMNPQRSTUVWXYZ23 "))
        assertNull(normalizeFamilyCode("abc"))
        assertNull(normalizeFamilyCode(""))
    }

    @Test fun Firestore_응답_읽기() {
        val json = """
        {
          "documents": [
            {
              "name": "projects/suhyun-house/databases/(default)/documents/families/code/events/p1",
              "fields": {
                "title": {"stringValue": "수현 피아노"},
                "member": {"stringValue": "suhyun"},
                "start": {"stringValue": "2026-11-17"},
                "end": {"stringValue": ""},
                "time": {"stringValue": "16:00"},
                "memo": {"stringValue": ""},
                "repeat": {"stringValue": "weekly"},
                "repeatDays": {"arrayValue": {"values": [{"integerValue": "2"}, {"integerValue": "4"}]}},
                "repeatUntil": {"stringValue": ""},
                "exdates": {"arrayValue": {"values": [{"stringValue": "2026-11-19"}]}},
                "updatedAt": {"timestampValue": "2026-11-17T01:00:00Z"}
              }
            },
            {
              "name": "projects/suhyun-house/databases/(default)/documents/families/code/events/old",
              "fields": {
                "title": {"stringValue": "예전 일정"},
                "member": {"stringValue": "dad"},
                "start": {"stringValue": "2026-11-03"},
                "end": {"stringValue": ""},
                "time": {"stringValue": ""},
                "memo": {"stringValue": ""},
                "repeatDays": {"arrayValue": {}}
              }
            },
            {"name": "x/events/broken", "fields": {"title": {"stringValue": ""}}}
          ],
          "nextPageToken": "NEXT"
        }
        """.trimIndent()
        val (events, next) = parseFirestorePage(json)
        assertEquals("NEXT", next)
        assertEquals(2, events.size)
        assertEquals(
            Event("p1", "수현 피아노", "suhyun", "2026-11-17", "", "16:00", "weekly", listOf(2, 4), "", listOf("2026-11-19")),
            events[0],
        )
        assertEquals(Event("old", "예전 일정", "dad", "2026-11-03"), events[1])
    }

    @Test fun 빈_가족() {
        val (events, next) = parseFirestorePage("{}")
        assertEquals(0, events.size)
        assertNull(next)
    }
}
