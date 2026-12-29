package vn.muoi.troly

import org.json.JSONObject

/**
 * Tuyến có camera nhưng nguồn chỉ ghi số km, không biết đúng chỗ (tuyen.json).
 * Muối nhắc theo tuyến, không chấm lên bản đồ. hinh: các đoạn của tuyến, tọa độ độ × 100000.
 */
class TuyenCam(val ma: String, val ten: String, val soViTri: Int, val hinh: List<Pair<IntArray, IntArray>>) {
    val laCaoToc get() = ma.startsWith("ct:")
    val nhieu get() = soViTri >= 3
    /** Tên để nói và hiện: tên cao tốc trong nguồn hay viết tắt, máy đọc không rõ, nên chỉ nói "Cao tốc này". */
    val tenNoi get() = if (laCaoToc) "Cao tốc này" else ten
}

/** Một đoạn hình của tuyến, để tìm nhanh theo ô lưới. */
class ManhTuyen(val tuyen: TuyenCam, val la: IntArray, val lo: IntArray)

object DocTuyenCam {
    fun doc(chu: String): List<TuyenCam> {
        val ds = JSONObject(chu).optJSONArray("tuyen") ?: return emptyList()
        return (0 until ds.length()).mapNotNull { i ->
            val o = ds.getJSONObject(i)
            val h = o.optJSONArray("hinh") ?: return@mapNotNull null
            val hinh = (0 until h.length()).map { DocDuLieu.giaiMaPolyline(h.getString(it)) }.filter { it.first.size >= 2 }
            if (hinh.isEmpty()) null else TuyenCam(o.getString("ma"), o.optString("ten"), o.optInt("so_vi_tri", 1), hinh)
        }
    }
}

/**
 * Nhắc khi xe đã đi trên tuyến có camera được 300 m liền (cắt ngang qua tuyến thì không nhắc).
 * Đi tiếp trên tuyến đó thì cứ 20 km nhắc lại một lần (100 km nếu tuyến chỉ có một, hai vị trí). Hai tuyến khác nhau nhắc cách nhau ít nhất 1 phút.
 */
class NhacTuyen(private val kho: KhoDuLieu) {
    private val lien = HashMap<String, Double>()          // mã tuyến -> số mét vừa đi liền trên tuyến
    private val tuLanNhac = HashMap<String, Double>()     // mã tuyến -> số mét đã đi từ lần nhắc trước (kể cả khi rời tuyến)
    private var lucNoi = Long.MIN_VALUE / 2
    private var lucTruoc = Long.MIN_VALUE / 2

    /** Tuyến xe đang đi, để hiện lên màn hình. */
    var dangDi: TuyenCam? = null; private set

    fun xuLy(d: Diem, coHuong: Boolean): SuKien.TrenTuyenCamera? {
        val dut = d.lucMs - lucTruoc > 10_000 || d.lucMs < lucTruoc     // mới chạy, hoặc mất vị trí một lúc: đếm lại từ đầu
        val giay = if (dut) 0.0 else minOf(d.lucMs - lucTruoc, 5000L) / 1000.0
        if (dut) { lien.clear(); dangDi = null }
        if (d.lucMs < lucTruoc) lucNoi = Long.MIN_VALUE / 2     // đồng hồ bị chỉnh lùi
        lucTruoc = d.lucMs
        val buoc = (d.tocDoKmh ?: 0.0) / 3.6 * giay
        for (k in tuLanNhac.keys.toList()) tuLanNhac[k] = tuLanNhac.getValue(k) + buoc
        val hg = d.huong
        if (!coHuong || hg == null || d.saiSoM > 30) return null      // đứng chờ đèn, GPS kém: giữ nguyên, không đếm
        val chiu = 15.0 + minOf(d.saiSoM, 15.0)
        val khop = HashMap<String, TuyenCam>()
        for (m in kho.tuyenGan(d.lat, d.lon)) {
            if (m.tuyen.ma in khop) continue
            for (i in 1 until m.la.size) {
                val (cach, h) = HinhHoc.toiDoan(d.lat, d.lon, m.la[i - 1] / 1e5, m.lo[i - 1] / 1e5, m.la[i] / 1e5, m.lo[i] / 1e5)
                val l = HinhHoc.lech(hg, h)
                if (cach <= chiu && minOf(l, 180 - l) <= 30) { khop[m.tuyen.ma] = m.tuyen; break }
            }
        }
        lien.keys.retainAll(khop.keys)
        for (ma in khop.keys) lien[ma] = (lien[ma] ?: 0.0) + buoc
        val chac = khop.values.filter { lien.getValue(it.ma) >= DI_LIEN_M }.sortedByDescending { it.soViTri }
        dangDi = chac.firstOrNull()
        if (d.lucMs - lucNoi < 60_000) return null
        val t = chac.firstOrNull { (tuLanNhac[it.ma] ?: Double.MAX_VALUE) >= (if (it.nhieu) NHAC_LAI_M else NHAC_LAI_IT_M) } ?: return null
        tuLanNhac[t.ma] = 0.0
        lucNoi = d.lucMs
        return SuKien.TrenTuyenCamera(t)
    }

    companion object {
        const val DI_LIEN_M = 300.0
        const val NHAC_LAI_M = 20_000.0
        const val NHAC_LAI_IT_M = 100_000.0      // tuyến chỉ có một, hai vị trí: nhắc nhiều thành phiền
    }
}
