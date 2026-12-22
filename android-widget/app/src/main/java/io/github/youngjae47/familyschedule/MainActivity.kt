package io.github.youngjae47.familyschedule

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

/**
 * 설정 화면: 가족 초대 링크를 한 번 붙여넣으면 위젯이 그 가족 달력의 일정을 보여준다.
 * 연결된 뒤에는 앱을 열 때마다 일정을 새로 받아 위젯을 다시 그린다.
 */
class MainActivity : Activity() {

    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var save: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        input = findViewById(R.id.code)
        status = findViewById(R.id.status)
        save = findViewById(R.id.save)

        val store = ScheduleStore(this)
        store.familyCode?.let {
            input.setText(it)
            status.text = "✅ 가족 달력에 연결되어 있어요. 홈 화면에 위젯을 추가해 보세요."
        }

        save.setOnClickListener { connect(input.text.toString()) }
        findViewById<Button>(R.id.openWeb).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Config.WEB_URL)))
        }
    }

    /** 앱을 열면 일정을 새로 받아 위젯까지 바꾼다 */
    override fun onStart() {
        super.onStart()
        val store = ScheduleStore(this)
        if (store.familyCode == null || !save.isEnabled) return // 아직 연결 전이거나 연결하는 중
        val app = applicationContext
        ScheduleWidget.scheduleMidnight(app)
        val message = "일정을 새로 받는 중…"
        status.text = message
        Thread {
            val ok = store.refresh()
            ScheduleWidget.renderAll(app)
            val result = if (ok) "✅ 일정을 새로 받았어요. 위젯도 바뀌었어요." else "⚠ ${store.lastError}"
            runOnUiThread {
                // 그사이 ‘연결하기’를 눌렀다면 그 안내를 지우지 않는다
                if (status.text.toString() == message) status.text = result
            }
        }.start()
    }

    private var checkedClipboard = false

    // 안드로이드 10부터는 화면이 앞에 나온 뒤에만 클립보드를 읽을 수 있다
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !checkedClipboard && input.text.isEmpty()) {
            checkedClipboard = true
            pasteInviteFromClipboard()
        }
    }

    /** 복사해 둔 초대 링크가 있으면 미리 채워 준다 */
    private fun pasteInviteFromClipboard() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).coerceToText(this).toString()
        if (text.contains("family=") && normalizeFamilyCode(text) != null) {
            input.setText(text)
            status.text = "복사해 둔 초대 링크를 넣었어요. ‘연결하기’를 눌러 주세요."
        }
    }

    private fun connect(text: String) {
        val code = normalizeFamilyCode(text)
        if (code == null) {
            status.text = "⚠ 초대 링크가 올바르지 않아요. 가족 달력에서 ‘링크 복사’로 받은 링크 전체를 붙여넣어 주세요."
            return
        }
        save.isEnabled = false
        status.text = "가족 달력을 확인하는 중…"
        val store = ScheduleStore(this)
        Thread {
            val result = try {
                val events = store.fetch(code)
                store.save(code, events)
                ScheduleWidget.renderAll(applicationContext)
                "✅ 연결됐어요! 일정 ${events.size}개를 찾았어요.\n이제 홈 화면에 위젯을 추가해 보세요."
            } catch (e: FetchException) {
                "⚠ ${e.message}"
            }
            runOnUiThread {
                status.text = result
                save.isEnabled = true
            }
        }.start()
    }
}
