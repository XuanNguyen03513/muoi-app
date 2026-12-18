package vn.muoi.troly

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Giọng nói của Muối: bộ đọc chữ có sẵn của điện thoại (ưu tiên Google, tiếng Việt, giọng nữ, không cần mạng).
 * Khi Muối nói, xin Android "hạ âm" ứng dụng khác (Google Maps, nhạc) rồi trả lại khi nói xong.
 */
class Giong(nguGoc: Context, private val khiSanSang: (loi: String?) -> Unit) {
    private val ngu = nguGoc.applicationContext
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

    // Android có thể tắt bộ đọc chữ giữa chuyến (thiếu bộ nhớ, Google tự cập nhật) và KHÔNG tự nối lại:
    // mọi câu sau đó đều im lặng. Vì vậy Muối phải tự mở lại bộ đọc, giữ câu còn hạn để nói ngay khi mở xong.
    private val choMo = ArrayList<CauCho>()
    private var lanMo = 0
    private var lucMo = 0L
    private var loiLienTiep = 0
    private var daTat = false

    init { mo() }

    @Synchronized private fun mo() {
        if (daTat) return
        sanSang = false
        lucMo = SystemClock.elapsedRealtime()
        val lan = ++lanMo
        val cu = tts
        tts = null
        hang.xoaHet(); maDang = ""
        am.abandonAudioFocusRequest(xinHaAm)
        try { cu?.shutdown() } catch (e: Exception) { }
        val coGoogle = try { ngu.packageManager.getPackageInfo(GOOGLE_TTS, 0); true } catch (e: Exception) { false }
        val lang = TextToSpeech.OnInitListener { trangThai ->
            // Đưa về luồng chính: lúc này biến tts chắc chắn đã được gán.
            luongChinh.post { batDau(trangThai, lan) }
        }
        tts = if (coGoogle) TextToSpeech(ngu, lang, GOOGLE_TTS) else TextToSpeech(ngu, lang)
    }

    /** Gọi định kỳ khi đang đi: bộ đọc chưa mở được, hoặc đọc mãi không xong, thì mở lại. */
    @Synchronized fun kiemTra() {
        if (daTat) return
        val now = SystemClock.elapsedRealtime()
        if (!sanSang) { if (now - lucMo > 20_000) mo() }
        else if (hang.biTreo(now)) mo()
    }

    @Synchronized private fun batDau(trangThai: Int, lan: Int) {
        if (daTat || lan != lanMo) return
        if (trangThai != TextToSpeech.SUCCESS) { khiSanSang("Không mở được bộ đọc chữ của điện thoại. Em đang thử lại."); return }
        val t = tts ?: return
        val kq = t.setLanguage(Locale("vi", "VN"))
        if (kq == TextToSpeech.LANG_MISSING_DATA || kq == TextToSpeech.LANG_NOT_SUPPORTED) {
            khiSanSang("Điện thoại chưa có giọng đọc tiếng Việt. Anh cài \"Dịch vụ lời nói của Google\" và tải giọng Tiếng Việt.")
            return
        }
        // Chọn giọng tiếng Việt chạy không cần mạng; ưu tiên các giọng nữ quen thuộc của Google.
        try {
            // Bỏ giọng chưa tải về máy: chọn nhầm thì ra ngoài vùng có mạng là Muối không nói được.
            val vi = t.voices.orEmpty().filter { it.locale.language == "vi" && !it.isNetworkConnectionRequired &&
                it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true }
            val uuTien = listOf("vi-vn-x-gft-local", "vi-vn-x-vic-local", "vi-vn-language")
            val g = uuTien.firstNotNullOfOrNull { ten -> vi.firstOrNull { it.name == ten } } ?: vi.firstOrNull()
            if (g != null) t.voice = g
        } catch (e: Exception) { /* giữ giọng mặc định */ }
        t.setAudioAttributes(thuocTinh)
        t.setSpeechRate(1.05f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = xong(id, false)
            @Deprecated("Deprecated in Java") override fun onError(id: String?) = xong(id, true)
            override fun onError(id: String?, ma: Int) = xong(id, true)
        })
        sanSang = true
        loiLienTiep = 0
        khiSanSang(null)
        val now = SystemClock.elapsedRealtime()
        val giu = choMo.filter { it.hanMs >= now }
        choMo.clear()
        giu.forEach { noi(it) }
    }

    /** Đưa câu vào lượt nói (xem HangNoi: câu gấp ngắt câu thường, câu quá hạn thì bỏ). */
    @Synchronized fun noi(c: CauCho) {
        if (!sanSang) { if (!daTat) { choMo.add(c); if (choMo.size > 8) choMo.removeAt(0) }; return }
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
            // Bộ đọc đã bị tắt: giữ câu này, mở lại bộ đọc rồi nói ngay nếu còn hạn.
            // Vừa mở xong mà vẫn hỏng: để kiemTra() thử lại sau, không mở đi mở lại liên tục.
            choMo.add(c)
            if (SystemClock.elapsedRealtime() - lucMo > 5000) mo() else { sanSang = false; hang.xoaHet(); am.abandonAudioFocusRequest(xinHaAm) }
        }
    }

    @Synchronized private fun xong(id: String?, loi: Boolean) {
        if (id != maDang) return
        loiLienTiep = if (loi) loiLienTiep + 1 else 0
        if (loiLienTiep >= 2) { loiLienTiep = 0; mo(); return }
        val c = hang.xong(SystemClock.elapsedRealtime())
        if (c != null) doc(c) else am.abandonAudioFocusRequest(xinHaAm)
    }

    @Synchronized fun tat() {
        daTat = true; choMo.clear()
        tts?.stop(); tts?.shutdown(); tts = null; sanSang = false
        am.abandonAudioFocusRequest(xinHaAm)
    }

    private val luongChinh get() = Handler(Looper.getMainLooper())

    companion object { const val GOOGLE_TTS = "com.google.android.tts" }
}
