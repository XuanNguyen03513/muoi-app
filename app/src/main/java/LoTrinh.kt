package vn.muoi.troly

import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/** Lập lộ trình: tính tuyến từ vị trí hiện tại (GPS hoặc tạm theo mạng) tới điểm đến. */
object LoTrinh {
    /** Sai số vị trí lúc tính tuyến; nếu lúc đó chỉ có vị trí mạng thì khi có GPS sẽ tính lại cho chuẩn. */
    @Volatile private var saiSoLucTinh = 0f
    @Volatile private var lucTinhCuoi = 0L
    @Volatile private var lanTinh = 0

    fun tinh(diemDen: DiaDiem, tu: Location) {
        TrangThai.diemDen.value = diemDen
        TrangThai.dangTinhTuyen.value = true
        TrangThai.loiTuyen.value = null
        val lan = ++lanTinh
        lucTinhCuoi = SystemClock.elapsedRealtime()
        saiSoLucTinh = if (tu.hasAccuracy()) tu.accuracy else 999f
        Thread {
            try {
                val ds = TimDuong.timTuyen(tu.latitude, tu.longitude, diemDen.lat, diemDen.lon)
                val kho = DuLieuChung.kho
                val coCam = if (kho == null) ds else ds.map { it.kemCamera(TimDuong.cameraTrenTuyen(it, kho)) }
                if (lan != lanTinh) return@Thread   // đã có lần tính mới hơn
                if (coCam.isEmpty()) {
                    TrangThai.loiTuyen.value = "Không tìm được đường ô tô tới điểm này."
                } else {
                    TrangThai.cacTuyen.value = coCam
                    TrangThai.tuyenChon.value = 0
                }
            } catch (e: Exception) {
                if (lan == lanTinh) TrangThai.loiTuyen.value =
                    "Chưa tính được tuyến (cần có mạng). Anh thử lại sau ít phút."
            } finally {
                if (lan == lanTinh) TrangThai.dangTinhTuyen.value = false
            }
        }.start()
    }

    /** Chọn điểm đến. Chưa biết vị trí hiện tại thì chờ, có vị trí là tính ngay. */
    fun chonDiemDen(d: DiaDiem) {
        val l = TrangThai.viTri.value
        lanTinh++
        TrangThai.cacTuyen.value = emptyList()
        TrangThai.tuyenChon.value = 0
        if (l != null) tinh(d, l) else {
            TrangThai.diemDen.value = d
            TrangThai.dangTinhTuyen.value = false
            TrangThai.loiTuyen.value = "Đang chờ vị trí hiện tại của xe (Wi-Fi/mạng hoặc GPS)…"
            lucTinhCuoi = 0L
        }
    }
    
    /** Bấm "Thử lại" sau khi lỗi mạng. */
    fun tinhLai() {
        val d = TrangThai.diemDen.value ?: return
        val l = TrangThai.viTri.value
        if (l != null) tinh(d, l) else TrangThai.loiTuyen.value = "Chưa biết vị trí hiện tại của xe."
    }
    
    fun huy() {
        lanTinh++
        TrangThai.diemDen.value = null
        TrangThai.cacTuyen.value = emptyList()
        TrangThai.tuyenChon.value = 0
        TrangThai.dangTinhTuyen.value = false
        TrangThai.loiTuyen.value = null
    }

    /**
     * Gọi mỗi khi có vị trí mới. Tự tính lại tuyến khi:
     *  - lúc trước chỉ có vị trí tạm theo mạng (sai số lớn), nay đã có GPS tốt; hoặc
     *  - xe đã đi lệch khỏi tuyến hơn 120 m (rẽ khác đường).
     * Không tính lại quá dày: cách nhau ít nhất 30 giây.
     */
    fun khiCoViTri(l: Location) {
        val den = TrangThai.diemDen.value ?: return
        val ds = TrangThai.cacTuyen.value
        if (TrangThai.dangTinhTuyen.value) return
        // Đang chờ vị trí (chọn điểm đến khi chưa có vị trí): có vị trí là tính ngay.
        if (ds.isEmpty()) { if (lucTinhCuoi == 0L) tinh(den, l); return }
        if (SystemClock.elapsedRealtime() - lucTinhCuoi < 30_000) return
        val saiSo = if (l.hasAccuracy()) l.accuracy else 999f
        if (saiSo > 40f) return
        val t = ds.getOrNull(TrangThai.tuyenChon.value) ?: ds[0]
        if (HinhHoc.khoangCach(l.latitude, l.longitude, den.lat, den.lon) < 150) return   // đã tới nơi
        val lech = TimDuong.cachTuyen(t, l.latitude, l.longitude)
        if (saiSoLucTinh > 80f || lech > 120 + saiSo) tinh(den, l)
    }

    /** Mở Google Maps tìm địa chỉ anh gõ (Google Maps tự tìm; Muối không lấy dữ liệu của Google). */
    fun timTrongGoogleMaps(ngu: Context, chu: String): Boolean {
        val q = Uri.encode(chu)
        return try {
            ngu.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q"))
                    .setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ); true
        } catch (e: Exception) {
            try {
                ngu.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$q"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ); true
            } catch (e2: Exception) { false }
        }
    }

    /** Mở Google Maps dẫn đường tới điểm đến (Google Maps tự chọn đường). */
    fun moGoogleMaps(ngu: Context, den: DiaDiem): Boolean {
        val dh = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${den.lat},${den.lon}&mode=d"))
            .setPackage("com.google.android.apps.maps")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ngu.startActivity(dh); true } catch (e: Exception) {
            try {
                ngu.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("geo:${den.lat},${den.lon}?q=${den.lat},${den.lon}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ); true
            } catch (e2: Exception) { false }
        }
    }

    // ---- Điểm đến gần đây: chỉ lưu trong điện thoại, tối đa 6 điểm. ----
    private const val KHOA_GAN_DAY = "diem_den_gan_day"

    fun ganDay(ngu: Context): List<DiaDiem> = try {
        val a = JSONArray(ngu.getSharedPreferences("cai_dat", 0).getString(KHOA_GAN_DAY, "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            DiaDiem(o.getString("ten"), o.optString("dia_chi"), o.getDouble("lat"), o.getDouble("lon"))
        }
    } catch (e: Exception) { emptyList() }

    fun luuGanDay(ngu: Context, d: DiaDiem) {
        val ds = (listOf(d) + ganDay(ngu).filter {
            HinhHoc.khoangCach(it.lat, it.lon, d.lat, d.lon) > 50 || it.ten != d.ten
        }).take(6)
        val a = JSONArray()
        for (x in ds) a.put(JSONObject().put("ten", x.ten).put("dia_chi", x.diaChi).put("lat", x.lat).put("lon", x.lon))
        ngu.getSharedPreferences("cai_dat", 0).edit().putString(KHOA_GAN_DAY, a.toString()).apply()
    }
}
