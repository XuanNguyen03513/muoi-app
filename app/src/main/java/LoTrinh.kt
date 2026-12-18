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
                val ds = TimDuong.timTuyen(
                    listOf(tu.latitude to tu.longitude) + conPhaiDung().map { it.lat to it.lon } + listOf(diemDen.lat to diemDen.lon)
                )
                val kho = DuLieuChung.kho
                val coCam = if (kho == null) ds else ds.map {
                    it.kemCamera(TimDuong.cameraTrenTuyen(it, kho))
                        .kemTram(TramTrenDuong.tramTrenTuyen(it, kho), TramTrenDuong.doanCamOToTrenTuyen(it, kho))
                }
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
        TrangThai.diemDungDaQua.value = 0
        TrangThai.dangThemDiemDung.value = false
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
    
    // ---- Điểm dừng giữa đường (tối đa 3) ----
    const val TOI_DA_DIEM_DUNG = 3

    /** Các điểm dừng chưa tới, theo thứ tự. */
    fun conPhaiDung(): List<DiaDiem> = TrangThai.diemDung.value.drop(TrangThai.diemDungDaQua.value)

    fun themDiemDung(d: DiaDiem) {
        TrangThai.dangThemDiemDung.value = false
        val ds = TrangThai.diemDung.value
        if (ds.size >= TOI_DA_DIEM_DUNG) return
        TrangThai.diemDung.value = ds + d
        tinhLai()
    }

    fun xoaDiemDung(i: Int) {
        // Xóa điểm đã tới: số điểm đã qua cũng giảm, nếu không điểm dừng kế tiếp bị bỏ sót.
        if (i < TrangThai.diemDungDaQua.value) TrangThai.diemDungDaQua.value--
        TrangThai.diemDung.value = TrangThai.diemDung.value.filterIndexed { k, _ -> k != i }
        tinhLai()
    }

    /** Đưa điểm dừng thứ i lên trước một bậc. */
    fun lenDiemDung(i: Int) {
        val ds = TrangThai.diemDung.value.toMutableList()
        if (i <= 0 || i >= ds.size) return
        ds[i - 1] = ds[i].also { ds[i] = ds[i - 1] }
        TrangThai.diemDung.value = ds
        tinhLai()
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
        TrangThai.diemDung.value = emptyList()
        TrangThai.diemDungDaQua.value = 0
        TrangThai.dangThemDiemDung.value = false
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
    fun khiCoViTri(l: Location): String? {
        val den = TrangThai.diemDen.value ?: return null
        // Tới điểm dừng (khi đang đi): báo, rồi tuyến tiếp theo đi tới điểm dừng sau / điểm đến.
        var cau: String? = null
        val tiep = conPhaiDung().firstOrNull()
        if (tiep != null && TrangThai.dangChay.value) {
            val saiSoTam = if (l.hasAccuracy()) minOf(l.accuracy, 40f) else 40f
            if (HinhHoc.khoangCach(l.latitude, l.longitude, tiep.lat, tiep.lon) < 100 + saiSoTam) {
                val so = TrangThai.diemDungDaQua.value + 1
                TrangThai.diemDungDaQua.value = so
                val conLai = conPhaiDung()
                cau = "Đã tới điểm dừng $so, ${tiep.ten}. " +
                    (if (conLai.isEmpty()) "Tiếp theo Muối đưa anh tới ${den.ten}." else "Điểm dừng tiếp theo là ${conLai[0].ten}.")
            }
        }
        // Trạm dừng nghỉ phía trước khoảng 5 km (theo tuyến đang đi).
        if (TrangThai.dangChay.value) nhacDungNghi(l)?.let { cau = if (cau == null) it else "$cau $it" }
        khiCoViTriTinhLai(l, den)
        return cau
    }

    private val daNhacDungNghi = HashSet<String>()

    /** Bắt đầu chuyến mới: trạm dừng nghỉ được nhắc lại từ đầu. */
    fun batDauChuyen() = daNhacDungNghi.clear()

    private fun nhacDungNghi(l: Location): String? {
        val t = TrangThai.cacTuyen.value.getOrNull(TrangThai.tuyenChon.value) ?: return null
        val dn = t.trams.filter { it.tram.loai == "dung_nghi" }
        if (dn.isEmpty()) return null
        val (cach, daDi) = TimDuong.viTriTrenTuyen(t, l.latitude, l.longitude)
        if (cach > 60) return null
        val toi = dn.firstOrNull { it.tram.id !in daNhacDungNghi && it.cachDauM - daDi in 2500.0..5500.0 } ?: return null
        daNhacDungNghi.add(toi.tram.id)
        val km = Math.round((toi.cachDauM - daDi) / 1000.0)
        val ten = toi.tram.ten.takeIf { it.isNotEmpty() }?.let { " $it" } ?: ""
        return "Phía trước khoảng $km ki lô mét có trạm dừng nghỉ$ten" + (if (toi.tram.coXang) ", có cây xăng." else ".")
    }

    private fun khiCoViTriTinhLai(l: Location, den: DiaDiem) {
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
        val dung = conPhaiDung()
        if (dung.isNotEmpty()) {
            // Có điểm dừng: dùng đường dẫn chỉ đường của Google Maps (nhận được các điểm dừng).
            val url = "https://www.google.com/maps/dir/?api=1&travelmode=driving&dir_action=navigate" +
                "&destination=${den.lat},${den.lon}&waypoints=" + Uri.encode(dung.joinToString("|") { "${it.lat},${it.lon}" })
            val y = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try { ngu.startActivity(Intent(y).setPackage("com.google.android.apps.maps")); true } catch (e: Exception) {
                try { ngu.startActivity(y); true } catch (e2: Exception) { false }
            }
        }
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

    // ---- Địa điểm hay đi (⭐): anh tự lưu, chỉ nằm trong điện thoại, tối đa 12 điểm. ----
    private const val KHOA_HAY_DI = "dia_diem_hay_di"

    private fun docDs(ngu: Context, khoa: String): List<DiaDiem> = try {
        val a = JSONArray(ngu.getSharedPreferences("cai_dat", 0).getString(khoa, "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            DiaDiem(o.getString("ten"), o.optString("dia_chi"), o.getDouble("lat"), o.getDouble("lon"))
        }
    } catch (e: Exception) { emptyList() }

    private fun ghiDs(ngu: Context, khoa: String, ds: List<DiaDiem>) {
        val a = JSONArray()
        for (x in ds) a.put(JSONObject().put("ten", x.ten).put("dia_chi", x.diaChi).put("lat", x.lat).put("lon", x.lon))
        ngu.getSharedPreferences("cai_dat", 0).edit().putString(khoa, a.toString()).apply()
    }

    private fun cungCho(a: DiaDiem, b: DiaDiem) = HinhHoc.khoangCach(a.lat, a.lon, b.lat, b.lon) < 30

    fun hayDi(ngu: Context): List<DiaDiem> = docDs(ngu, KHOA_HAY_DI)

    fun laHayDi(ngu: Context, d: DiaDiem) = hayDi(ngu).any { cungCho(it, d) }

    /** Lưu với tên anh đặt (ví dụ "Nhà", "Công ty may"); trùng chỗ thì thay tên. */
    fun luuHayDi(ngu: Context, d: DiaDiem, ten: String) {
        val moi = d.copy(ten = ten.trim().ifEmpty { d.ten })
        ghiDs(ngu, KHOA_HAY_DI, (hayDi(ngu).filterNot { cungCho(it, d) } + moi).take(12))
    }

    fun boHayDi(ngu: Context, d: DiaDiem) = ghiDs(ngu, KHOA_HAY_DI, hayDi(ngu).filterNot { cungCho(it, d) })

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
