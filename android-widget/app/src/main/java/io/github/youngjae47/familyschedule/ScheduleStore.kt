package io.github.youngjae47.familyschedule

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// 가족 달력과 같은 Firebase 프로젝트 (웹앱 js/firebase-config.js와 같은 값)
object Config {
    const val PROJECT_ID = "suhyun-house"
    const val API_KEY = "AIzaSyCag9VIxtrjFkOiMeiqaM08ZssyNrDqa9Y"
    const val WEB_URL = "https://youngjae47.github.io/-/"
}

/** 사람이 읽을 수 있는 이유를 담은 불러오기 실패 */
class FetchException(message: String, val network: Boolean = false) : Exception(message)

/**
 * 가족 코드와 마지막으로 받은 일정을 휴대폰에 보관하고, Firestore에서 일정을 받아온다.
 * 일정은 읽기만 한다. (입력 · 수정은 웹앱에서)
 */
class ScheduleStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("family_widget", Context.MODE_PRIVATE)

    val familyCode: String? get() = prefs.getString(KEY_CODE, null)
    val lastUpdated: Long get() = prefs.getLong(KEY_UPDATED, 0L)
    val lastError: String? get() = prefs.getString(KEY_ERROR, null)
    /** 마지막 실패가 인터넷 연결 때문이었는지 (휴대폰이 잠자는 동안 흔함) */
    val lastErrorWasNetwork: Boolean get() = prefs.getBoolean(KEY_ERROR_NETWORK, false)

    /** 위젯마다 보고 있는 달 (이번 달에서 몇 달 떨어졌는지) */
    fun monthOffset(widgetId: Int): Int = prefs.getInt("month_$widgetId", 0)
    fun setMonthOffset(widgetId: Int, offset: Int) {
        prefs.edit().putInt("month_$widgetId", offset.coerceIn(-24, 24)).apply()
    }

    fun cachedEvents(): List<Event> = try {
        val arr = JSONArray(prefs.getString(KEY_EVENTS, "[]"))
        (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    /** 가족 코드를 바꾸고 받아 둔 일정을 저장한다 */
    fun save(code: String, events: List<Event>) {
        prefs.edit()
            .putString(KEY_CODE, code)
            .putString(KEY_EVENTS, JSONArray(events.map { toJson(it) }).toString())
            .putLong(KEY_UPDATED, System.currentTimeMillis())
            .remove(KEY_ERROR)
            .remove(KEY_ERROR_NETWORK)
            .commit()
    }

    /** 저장된 가족 코드로 다시 받아온다. 실패하면 이전 일정은 그대로 두고 오류만 기록한다. */
    fun refresh(): Boolean {
        val code = familyCode ?: return false
        return try {
            val events = fetch(code)
            // 받는 사이에 다른 가족 코드로 연결했다면 옛 일정으로 덮어쓰지 않는다
            if (familyCode == code) save(code, events)
            true
        } catch (e: FetchException) {
            prefs.edit().putString(KEY_ERROR, e.message).putBoolean(KEY_ERROR_NETWORK, e.network).commit()
            false
        }
    }

    /** Firestore REST로 families/{code}/events 전체를 받는다 (여러 쪽이면 모두) */
    fun fetch(code: String): List<Event> {
        val all = ArrayList<Event>()
        var pageToken: String? = null
        var pages = 0
        do {
            val url = buildString {
                append("https://firestore.googleapis.com/v1/projects/${Config.PROJECT_ID}/databases/(default)/documents/")
                append("families/$code/events?pageSize=300&key=${Config.API_KEY}")
                if (pageToken != null) append("&pageToken=").append(URLEncoder.encode(pageToken, "UTF-8"))
            }
            val (events, next) = parseFirestorePage(get(url))
            all.addAll(events)
            pageToken = next
        } while (pageToken != null && ++pages < 20)
        return all
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = conn.responseCode
            if (status == 200) return conn.inputStream.bufferedReader().use { it.readText() }
            throw FetchException(
                when (status) {
                    403 -> "가족 코드가 맞지 않거나, 저장소 보안 규칙이 아직 게시되지 않았어요."
                    404 -> "가족 달력 저장소를 찾지 못했어요."
                    else -> "일정을 받지 못했어요. (서버 응답 $status)"
                }
            )
        } catch (e: IOException) {
            throw FetchException("인터넷 연결을 확인해 주세요.", network = true)
        } finally {
            conn.disconnect()
        }
    }

    private fun toJson(e: Event) = JSONObject()
        .put("id", e.id).put("title", e.title).put("member", e.member)
        .put("start", e.start).put("end", e.end).put("time", e.time)
        .put("repeat", e.repeat).put("repeatDays", JSONArray(e.repeatDays))
        .put("repeatUntil", e.repeatUntil).put("exdates", JSONArray(e.exdates))

    private fun fromJson(o: JSONObject): Event {
        val days = o.optJSONArray("repeatDays") ?: JSONArray()
        val ex = o.optJSONArray("exdates") ?: JSONArray()
        return Event(
            id = o.getString("id"),
            title = o.getString("title"),
            member = o.optString("member", "family"),
            start = o.getString("start"),
            end = o.optString("end"),
            time = o.optString("time"),
            repeat = o.optString("repeat"),
            repeatDays = (0 until days.length()).map { days.getInt(it) },
            repeatUntil = o.optString("repeatUntil"),
            exdates = (0 until ex.length()).map { ex.getString(it) },
        )
    }

    private companion object {
        const val KEY_CODE = "family_code"
        const val KEY_EVENTS = "events"
        const val KEY_UPDATED = "updated_at"
        const val KEY_ERROR = "error"
        const val KEY_ERROR_NETWORK = "error_network"
    }
}
