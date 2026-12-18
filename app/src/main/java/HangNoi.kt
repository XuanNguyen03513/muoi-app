package vn.muoi.troly

/** Một câu chờ nói. uuTien: 3 gấp, 2 quan trọng, 1 thường, 0 phụ. Quá hanMs mà chưa tới lượt thì bỏ (nói muộn dễ gây hiểu sai). */
class CauCho(val chu: String, val uuTien: Int, val hanMs: Long)

/**
 * Xếp lượt nói: mỗi lúc chỉ một câu. Câu gấp ngắt câu không gấp; câu chờ quá hạn thì bỏ.
 * Không phụ thuộc Android, để lái thử trên máy chủ đúng như trên xe.
 */
class HangNoi {
    private val cho = ArrayList<CauCho>()
    private var batDau = 0L
    var dang: CauCho? = null; private set
    /** Các câu phải bỏ vì chờ quá hạn (để xem lại khi lái thử). */
    var bo = ArrayList<CauCho>(); private set
    var soNgat = 0; private set

    /** Thêm một câu. Trả về câu phải đọc ngay (ngắt câu đang đọc, nếu có), hoặc null nếu phải chờ. */
    fun them(c: CauCho, now: Long): CauCho? {
        // Bộ đọc bị treo, không báo đã đọc xong: coi như xong, để Muối không im lặng mãi.
        if (biTreo(now)) dang = null
        val d = dang
        if (d != null && c.uuTien >= GAP && d.uuTien < GAP) {
            soNgat++
            if (d.uuTien == 2) cho.add(d)        // câu quan trọng bị ngắt: đọc lại sau, nếu còn kịp
            return dat(c, now)
        }
        cho.add(c)
        return if (d == null) lay(now) else null
    }

    /** Câu đang đọc kéo dài quá mức: bộ đọc đã treo hoặc bị tắt. */
    fun biTreo(now: Long) = dang?.let { now - batDau > 2 * uocMs(it.chu) + 5000 } ?: false

    /** Đọc xong một câu: trả về câu tiếp theo, hoặc null nếu hết. */
    fun xong(now: Long): CauCho? { dang = null; return lay(now) }

    fun xoaHet() { cho.clear(); dang = null }

    private fun lay(now: Long): CauCho? {
        val quaHan = cho.filter { it.hanMs < now }
        cho.removeAll(quaHan.toSet())
        if (bo.size < 200) bo.addAll(quaHan)
        val c = cho.maxByOrNull { it.uuTien } ?: return null     // cùng mức thì câu tới trước nói trước
        cho.remove(c)
        return dat(c, now)
    }

    private fun dat(c: CauCho, now: Long): CauCho { dang = c; batDau = now; return c }

    companion object {
        const val GAP = 3
        /** Thời gian đọc ước tính: khoảng 4,5 tiếng mỗi giây. */
        fun uocMs(chu: String): Long = 500L + chu.trim().split(Regex("\\s+")).size * 220L
    }
}

/** Báo bằng giọng khi mất GPS, để anh biết lúc đó Muối không cảnh báo được. */
class CanhGps {
    private var mat = false
    private var daNoi = false
    private var lucNoi = Long.MIN_VALUE / 2

    /** lucTot: lần cuối có vị trí tốt (null = chưa có lần nào từ lúc bắt đầu). */
    fun kiemTra(now: Long, lucBatDau: Long, lucTot: Long?): String? {
        val cach = now - (lucTot ?: lucBatDau)
        if (!mat && cach > (if (lucTot == null) 60_000 else 15_000)) {
            mat = true
            if (now - lucNoi < 180_000) return null
            lucNoi = now; daNoi = true
            return if (lucTot == null) "Em chưa bắt được GPS, chưa cảnh báo được." else "Mất tín hiệu GPS, em tạm thời không cảnh báo được."
        }
        if (mat && lucTot != null && cach < 3000) {
            mat = false
            if (daNoi) { daNoi = false; return "Có GPS rồi, em cảnh báo tiếp." }
        }
        return null
    }
}
