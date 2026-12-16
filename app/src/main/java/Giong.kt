package vn.muoi.troly

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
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
    private var dangNoi = 0
    private var soCau = 0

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
            override fun onDone(id: String?) = xong()
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = xong()
            override fun onError(id: String?, ma: Int) = xong()
        })
        sanSang = true
        khiSanSang(null)
    }

    /** gap = true: cắt câu đang nói để nói câu này ngay (cảnh báo gần, quá tốc độ gấp). */
    @Synchronized fun noi(cau: String, gap: Boolean = false) {
        val t = tts ?: return
        if (!sanSang) return
        if (dangNoi == 0 || gap) am.requestAudioFocus(xinHaAm)
        if (gap) dangNoi = 0
        dangNoi++
        val thamSo = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f) }
        t.speak(cau, if (gap) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, thamSo, "muoi-${soCau++}")
    }

    @Synchronized private fun xong() {
        dangNoi = (dangNoi - 1).coerceAtLeast(0)
        if (dangNoi == 0) am.abandonAudioFocusRequest(xinHaAm)
    }

    fun tat() {
        tts?.stop(); tts?.shutdown(); tts = null; sanSang = false
        am.abandonAudioFocusRequest(xinHaAm)
    }

    companion object { const val GOOGLE_TTS = "com.google.android.tts" }
}
