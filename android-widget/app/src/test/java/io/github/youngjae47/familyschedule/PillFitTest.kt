package io.github.youngjae47.familyschedule

import org.junit.Assert.assertEquals
import org.junit.Test

class PillFitTest {
    // 휴대폰 화면을 채운 위젯: 칸 폭 약 50dp, 막대 글자 영역 약 43dp, 글자 11dp
    private val avail = 43.0
    private val text = 11.0

    @Test fun 짧은_이름은_한_줄() {
        assertEquals(1, PillFit.lines("필라", avail, text))
        assertEquals(1, PillFit.lines("MBC홍보", avail, text))
    }

    @Test fun 두_단어_이름은_두_줄() {
        assertEquals(2, PillFit.lines("100일 촬영", avail, text))
        assertEquals(2, PillFit.lines("점심 훈장골", avail, text))
        assertEquals(2, PillFit.lines("자동차 보험", avail, text))
    }

    @Test fun 다_들어가면_모두() {
        assertEquals(3, PillFit.count(listOf("시댁식구", "점심 훈장골", "뮤지컬 빨래"), 76, avail, text))
    }

    @Test fun 넘치면_더보기_자리를_남긴다() {
        // 19 + 28 + 28 + 28 = 103 > 76 → "+N" 19 + 19 + 28 = 66 → 2개
        assertEquals(2, PillFit.count(listOf("필라", "점심 훈장골", "뮤지컬 빨래", "자동차 보험"), 76, avail, text))
    }

    @Test fun 적어도_하나는_넣는다() {
        assertEquals(1, PillFit.count(listOf("점심 훈장골", "뮤지컬 빨래"), 20, avail, text))
    }
}
