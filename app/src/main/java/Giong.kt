package vn.muoi.troly

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Giọng nói của Muối: bộ đọc chữ có sẵn của điện thoại (ưu tiên Google, tiếng Việt, giọng nữ, không cần mạng).
 * Khi Muối nói, xin Android "hạ âm" ứng dụng khác (Google Maps, nhạc) rồi trả lại khi nói xong.
 */
class Giong(ngu: Context, private val khiSanSang: (loi: String?) -> Unit) {
    private val am = ngu.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val thuocTinh = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val xinHaAm = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(thuocTinh)
        .setOnAudioFocusChangeListener { }
        .build()

    private var tts: TextToSpeech? = null
    @Volatile var sanSang = false; private set
    private val hang = HangNoi()
    private var soCau = 0
    private var maDang = ""          // mã câu đang đọc, để bỏ qua tin báo của câu đã bị ngắt

    init {
        val coGoogle = try { ngu.packageManager.getPackageInfo(GOOGLE_TTS, 0); true } catch (e: Exception) { false }
        val lang = TextToSpeech.OnInitListener { trangThai -> batDau(trangThai) }
        tts = if (coGoogle) TextToSpeech(ngu, lang, GOOGLE_TTS) else TextToSpeech(ngu, lang)
    }

    private fun batDau(trangThai: Int) {
        if (trangThai != TextToSpeech.SUCCESS) { khiSanSang("Không mở được bộ đọc chữ của điện thoại."); return }
        val t = tts ?: return
        val kq = t.setLanguage(Locale("vi", "VN"))
        if (kq == TextToSpeech.LANG_MISSING_DATA || kq == TextToSpeech.LANG_NOT_SUPPORTED) {
            khiSanSang("Điện thoại chưa có giọng đọc tiếng Việt. Anh cài \"Dịch vụ lời nói của Google\" và tải giọng Tiếng Việt.")
            return
        }
        // Chọn giọng tiếng Việt chạy không cần mạng; ưu tiên các giọng nữ quen thuộc của Google.
        try {
            val vi = t.voices.orEmpty().filter { it.locale.language == "vi" && !it.isNetworkConnectionRequired }
            val uuTien = listOf("vi-vn-x-gft-local", "vi-vn-x-vic-local", "vi-vn-language")
            val g = uuTien.firstNotNullOfOrNull { ten -> vi.firstOrNull { it.name == ten } } ?: vi.firstOrNull()
            if (g != null) t.voice = g
        } catch (e: Exception) { /* giữ giọng mặc định */ }
        t.setAudioAttributes(thuocTinh)
        t.setSpeechRate(1.05f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = xong(id)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = xong(id)
            override fun onError(id: String?, ma: Int) = xong(id)
        })
        sanSang = true
        khiSanSang(null)
    }

    /** Đưa câu vào lượt nói (xem HangNoi: câu gấp ngắt câu thường, câu quá hạn thì bỏ). */
    @Synchronized fun noi(c: CauCho) {
        if (!sanSang) return
        hang.them(c, SystemClock.elapsedRealtime())?.let { doc(it) }
    }

    /** Bỏ mọi câu đang chờ, nói ngay câu này (lời chào khi kết thúc). */
    @Synchronized fun noiCuoi(chu: String) {
        if (!sanSang) return
        hang.xoaHet()
        noi(CauCho(chu, 1, Long.MAX_VALUE))
    }

    private fun doc(c: CauCho) {
        val t = tts ?: return
        am.requestAudioFocus(xinHaAm)
        maDang = "muoi-${soCau++}"
        val thamSo = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        if (t.speak(c.chu, TextToSpeech.QUEUE_FLUSH, thamSo, maDang) != TextToSpeech.SUCCESS) {
            // Bộ đọc không nhận: bỏ lượt này, trả lại âm lượng cho nhạc, câu sau thử lại.
            hang.xoaHet()
            am.abandonAudioFocusRequest(xinHaAm)
        }
    }

    @Synchronized private fun xong(id: String?) {
        if (id != maDang) return
        val c = hang.xong(SystemClock.elapsedRealtime())
        if (c != null) doc(c) else am.abandonAudioFocusRequest(xinHaAm)
    }

    fun tat() {
        tts?.stop(); tts?.shutdown(); tts = null; sanSang = false
        am.abandonAudioFocusRequest(xinHaAm)
    }

    companion object { const val GOOGLE_TTS = "com.google.android.tts" }
}
