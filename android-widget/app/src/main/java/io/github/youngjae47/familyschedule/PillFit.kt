package io.github.youngjae47.familyschedule

import kotlin.math.ceil

/**
 * 큰 위젯 날짜 칸에 일정 막대를 몇 개 넣을지 정한다.
 * 칸 폭보다 긴 이름은 두 줄로 접히므로 그만큼 높이를 더 쓴다.
 */
object PillFit {
    const val ONE_LINE_DP = 19 // 막대 17dp + 위 여백 2dp
    const val TWO_LINE_DP = 28 // 두 줄 막대 약 26dp + 위 여백 2dp

    /** 글자 폭을 글자 크기(em) 단위로 어림한다: 한글 0.8, 영문 · 숫자 0.55, 띄어쓰기 0.3 (조금 넉넉하게) */
    fun widthEm(text: String): Double = text.sumOf { ch ->
        when {
            ch == ' ' -> 0.3
            ch.code < 0x80 -> 0.55
            else -> 0.8
        }
    }

    /** 이 이름이 막대 안에서 몇 줄이 되는지 (최대 2줄) */
    fun lines(text: String, availDp: Double, textDp: Double): Int {
        if (availDp <= 0) return 1
        return ceil(widthEm(text) * textDp / availDp).toInt().coerceIn(1, 2)
    }

    fun heightDp(text: String, availDp: Double, textDp: Double): Int =
        if (lines(text, availDp, textDp) >= 2) TWO_LINE_DP else ONE_LINE_DP

    /**
     * 칸 높이(spaceDp) 안에 앞에서부터 몇 개를 넣을 수 있는지.
     * 다 못 넣으면 "+N" 막대 한 줄 자리를 남긴다. 적어도 1개는 넣는다.
     */
    fun count(labels: List<String>, spaceDp: Int, availDp: Double, textDp: Double): Int {
        val heights = labels.map { heightDp(it, availDp, textDp) }
        if (heights.sum() <= spaceDp) return labels.size
        var used = ONE_LINE_DP // "+N" 자리
        var n = 0
        for (h in heights) {
            if (used + h > spaceDp) break
            used += h
            n++
        }
        return n.coerceAtLeast(1)
    }
}
