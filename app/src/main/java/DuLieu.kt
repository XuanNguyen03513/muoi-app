package vn.muoi.troly

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.math.cos

/** Một camera trong dữ liệu. Vị trí, loại, độ tin cậy và mô tả lấy từ kho muoi-data. */
class Camera(
    val id: String,
    val lat: Double,
    val lon: Double,
    val loai: String,        // den_do, toc_do, giam_sat, di_dong
    val tinCay: String,      // cao, vua, thap
    val moTa: String,        // ví dụ "Võ Chí Công - Xuân La" (nếu nguồn có ghi)
)

/** Một đoạn đường có giới hạn tốc độ. Tọa độ lưu dạng số nguyên (độ × 100000) cho nhẹ bộ nhớ. */
class DoanDuong(
    val loaiDuong: Int,
    val gioiHanBanDo: Int,   // 0 = bản đồ không ghi
    val co: Int,             // 1 một chiều, 2 khu đông dân cư (đoán), 4 đường nhánh nối
    val uocTinh: Int,        // km/h theo Thông tư 38/2024 khi bản đồ không ghi
    val lat: IntArray,
    val lon: IntArray,
) {
    val motChieu get() = co and 1 != 0
    val laNhanh get() = co and 4 != 0
    val gioiHan get() = if (gioiHanBanDo > 0) gioiHanBanDo else uocTinh
    val laUocTinh get() = gioiHanBanDo <= 0
}

/**
 * Kho dữ liệu trong bộ nhớ, có chia ô lưới 0,01 độ (khoảng 1,1 km) để tìm nhanh những gì ở gần xe.
 * Không phụ thuộc Android, để thử được trên máy tính.
 */
class KhoDuLieu(
    val cameras: List<Camera>,
    val doan: List<DoanDuong>,
    val bienCam: List<DiemCam> = emptyList(),
    val tram: List<Tram> = emptyList(),
    val doanCam: List<DoanCam> = emptyList(),
    val luuY: List<DiemLuuY> = emptyList(),
    val tuyenCam: List<TuyenCam> = emptyList(),
) {
    private val oCamera = HashMap<Long, MutableList<Camera>>()
    private val oDoan = HashMap<Long, MutableList<DoanDuong>>()
    private val oBienCam = HashMap<Long, MutableList<DiemCam>>()
    private val oTram = HashMap<Long, MutableList<Tram>>()
    private val oDoanCam = HashMap<Long, MutableList<DoanCam>>()
    private val oLuuY = HashMap<Long, MutableList<DiemLuuY>>()
    private val oTuyen = HashMap<Long, MutableList<ManhTuyen>>()

    init {
        for (c in cameras) oCamera.getOrPut(khoa(c.lat, c.lon)) { ArrayList(2) }.add(c)
        for (d in doan) {
            val daGan = HashSet<Long>()
            for (i in d.lat.indices) {
                // Đưa đoạn vào mọi ô mà các đỉnh của nó đi qua (và điểm giữa mỗi cạnh dài).
                daGan.add(khoa(d.lat[i] / 1e5, d.lon[i] / 1e5))
                if (i > 0) daGan.add(khoa((d.lat[i] + d.lat[i - 1]) / 2e5, (d.lon[i] + d.lon[i - 1]) / 2e5))
            }
            for (k in daGan) oDoan.getOrPut(k) { ArrayList(4) }.add(d)
        }
        for (b in bienCam) {
            val daGan = HashSet<Long>()
            for (i in b.laDuong.indices) {
                daGan.add(khoa(b.laDuong[i], b.loDuong[i]))
                if (i > 0) daGan.add(khoa((b.laDuong[i] + b.laDuong[i - 1]) / 2, (b.loDuong[i] + b.loDuong[i - 1]) / 2))
            }
            for (k in daGan) oBienCam.getOrPut(k) { ArrayList(2) }.add(b)
        }
        for (t in tram) oTram.getOrPut(khoa(t.lat, t.lon)) { ArrayList(2) }.add(t)
        for (p in luuY) oLuuY.getOrPut(khoa(p.lat, p.lon)) { ArrayList(2) }.add(p)
        for (t in tuyenCam) for ((la, lo) in t.hinh) {
            val m = ManhTuyen(t, la, lo)
            val daGan = HashSet<Long>()
            for (i in la.indices) {
                daGan.add(khoa(la[i] / 1e5, lo[i] / 1e5))
                if (i > 0) {
                    val n = 1 + (HinhHoc.khoangCach(la[i - 1] / 1e5, lo[i - 1] / 1e5, la[i] / 1e5, lo[i] / 1e5) / 500).toInt()
                    for (k in 1 until n) daGan.add(khoa((la[i - 1] + (la[i] - la[i - 1]) * k.toDouble() / n) / 1e5, (lo[i - 1] + (lo[i] - lo[i - 1]) * k.toDouble() / n) / 1e5))
                }
            }
            for (k in daGan) oTuyen.getOrPut(k) { ArrayList(2) }.add(m)
        }
        for (c in doanCam) {
            val daGan = HashSet<Long>()
            for (i in c.la.indices) {
                daGan.add(khoa(c.la[i], c.lo[i]))
                if (i > 0) {
                    // Cạnh dài (cao tốc): thêm vài điểm giữa cho khỏi sót ô.
                    val n = 1 + (HinhHoc.khoangCach(c.la[i - 1], c.lo[i - 1], c.la[i], c.lo[i]) / 500).toInt()
                    for (k in 1 until n) daGan.add(khoa(c.la[i - 1] + (c.la[i] - c.la[i - 1]) * k / n, c.lo[i - 1] + (c.lo[i] - c.lo[i - 1]) * k / n))
                }
            }
            for (k in daGan) oDoanCam.getOrPut(k) { ArrayList(2) }.add(c)
        }
    }

    fun cameraGan(lat: Double, lon: Double): List<Camera> = lanCan(oCamera, lat, lon)
    fun doanGan(lat: Double, lon: Double): List<DoanDuong> = lanCan(oDoan, lat, lon).distinct()
    fun bienCamGan(lat: Double, lon: Double): List<DiemCam> = lanCan(oBienCam, lat, lon).distinct()
    fun tramGan(lat: Double, lon: Double): List<Tram> = lanCan(oTram, lat, lon)
    fun tuyenGan(lat: Double, lon: Double): List<ManhTuyen> = lanCan(oTuyen, lat, lon).distinct()
    fun luuYGan(lat: Double, lon: Double): List<DiemLuuY> = lanCan(oLuuY, lat, lon)
    fun doanCamGan(lat: Double, lon: Double): List<DoanCam> = lanCan(oDoanCam, lat, lon).distinct()

    private fun <T> lanCan(bang: Map<Long, List<T>>, lat: Double, lon: Double): List<T> {
        val r = ArrayList<T>()
        val a = Math.floor(lat * 100).toLong(); val b = Math.floor(lon * 100).toLong()
        for (i in -1..1) for (j in -1..1) bang[(a + i) * 100000 + (b + j)]?.let { r.addAll(it) }
        return r
    }

    private fun khoa(lat: Double, lon: Double) = Math.floor(lat * 100).toLong() * 100000 + Math.floor(lon * 100).toLong()
}

/** Đọc các tệp dữ liệu (định dạng do xu_ly/cap_nhat.py của kho muoi-data xuất ra). */
object DocDuLieu {
    private val TEN_LOAI = setOf("den_do", "toc_do", "giam_sat", "di_dong")

    fun camera(chu: String): List<Camera> {
        val ds = JSONObject(chu).getJSONArray("camera")
        val r = ArrayList<Camera>(ds.length())
        for (i in 0 until ds.length()) {
            val o = ds.getJSONObject(i)
            if (o.optString("trang_thai", "hoat_dong") != "hoat_dong") continue
            val loai = o.optString("loai").takeIf { it in TEN_LOAI } ?: "giam_sat"
            r.add(Camera(o.getString("id"), o.getDouble("lat"), o.getDouble("lon"), loai,
                o.optString("tin_cay", "vua"), moTa(o.optJSONArray("nguon"))))
        }
        return r
    }

    /** Lấy ghi chú ngắn nhất, ưu tiên nguồn công an, làm mô tả vị trí. */
    private fun moTa(nguon: JSONArray?): String {
        if (nguon == null) return ""
        var tot = ""; var uuTien = -1
        for (i in 0 until nguon.length()) {
            val n = nguon.getJSONObject(i)
            val g = n.optString("ghi_chu").substringBefore(",").trim()
            if (g.isEmpty()) continue
            val u = if (n.optString("ten") == "cong_an") 2 else 1
            if (u > uuTien || (u == uuTien && g.length < tot.length)) { tot = g; uuTien = u }
        }
        return tot
    }

    fun tocDo(nen: ByteArray): List<DoanDuong> {
        val chu = GZIPInputStream(nen.inputStream()).readBytes().toString(Charsets.UTF_8)
        val ds = JSONObject(chu).getJSONArray("doan")
        val r = ArrayList<DoanDuong>(ds.length())
        for (i in 0 until ds.length()) {
            val a = ds.getJSONArray(i)
            val (la, lo) = giaiMaPolyline(a.getString(4))
            if (la.size < 2) continue
            r.add(DoanDuong(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3), la, lo))
        }
        return r
    }

    /** Giải mã "encoded polyline" (chuẩn mở của Google, độ chính xác 5 chữ số). */
    fun giaiMaPolyline(s: String): Pair<IntArray, IntArray> {
        val la = ArrayList<Int>(); val lo = ArrayList<Int>()
        var i = 0; var x = 0; var y = 0
        while (i < s.length) {
            for (k in 0..1) {
                var ketQua = 0; var dich = 0; var b: Int
                do {
                    b = s[i++].code - 63
                    ketQua = ketQua or ((b and 0x1f) shl dich)
                    dich += 5
                } while (b >= 0x20 && i < s.length)
                val d = if (ketQua and 1 != 0) (ketQua shr 1).inv() else ketQua shr 1
                if (k == 0) { y += d; la.add(y) } else { x += d; lo.add(x) }
            }
        }
        return la.toIntArray() to lo.toIntArray()
    }
}

/**
 * Tải dữ liệu từ kho muoi-data về máy, kiểm tra mã băm SHA-256, rồi mới thay tệp cũ.
 * Camera (nhẹ) tải mỗi lần có bản mới. Gói tốc độ (nặng 1–1,5 MB/tỉnh) chỉ tải khi chưa có,
 * khi đang dùng Wi-Fi, hoặc khi bản trên máy đã cũ hơn 7 ngày — để tiết kiệm 4G.
 */
class TaiDuLieu(private val thuMuc: File) {
    val goc = "https://raw.githubusercontent.com/XuanNguyen03513/muoi-data/main/"

    class KetQua(val khuVuc: List<String>, val soCamera: Int, val capNhatLuc: String, val loi: String?, val coMoi: Boolean = false)

    private var coMoi = false

    fun capNhat(coWifi: Boolean): KetQua {
        thuMuc.mkdirs()
        val loi = ArrayList<String>()
        val mucLuc = try {
            tai(goc + "du_lieu/muc_luc.json").also { JSONObject(it.toString(Charsets.UTF_8)); File(thuMuc, "muc_luc.json").writeBytes(it) }
        } catch (e: Exception) {
            loi.add("không tải được mục lục (${e.javaClass.simpleName})")
            File(thuMuc, "muc_luc.json").takeIf { it.exists() }?.readBytes()
                ?: return KetQua(emptyList(), 0, "", "Chưa có dữ liệu và không tải được. Anh bật mạng rồi thử lại.")
        }
        val ml = JSONObject(mucLuc.toString(Charsets.UTF_8))
        val ds = ml.getJSONArray("khu_vuc")
        val ten = ArrayList<String>(); var soCam = 0
        for (i in 0 until ds.length()) {
            val k = ds.getJSONObject(i)
            val ma = k.getString("ma")
            ten.add(k.optString("ten", ma)); soCam += k.optInt("so_camera")
            val tm = File(thuMuc, ma).apply { mkdirs() }
            try {
                taiNeuKhac(k.getString("tep"), k.getString("sha256"), File(tm, "camera.json"), true)
                taiNeuKhac(k.getString("tep_toc_do"), k.getString("sha256_toc_do"), File(tm, "toc_do.json.gz"), coWifi)
                // Biển cấm rẽ, cấm quay đầu, mũi tên làn (nhẹ, vài trăm KB): tải mỗi khi có bản mới.
                val tepBien = k.optString("tep_bien_cam")
                if (tepBien.isNotEmpty()) taiNeuKhac(tepBien, k.getString("sha256_bien_cam"), File(tm, "bien_cam.json"), true)
                // Trạm xăng, trạm sạc, trạm dừng nghỉ; đoạn cấm vượt, cấm ô tô.
                val tepTram = k.optString("tep_tram")
                if (tepTram.isNotEmpty()) taiNeuKhac(tepTram, k.getString("sha256_tram"), File(tm, "tram.json"), true)
                val tepDoan = k.optString("tep_doan_cam")
                if (tepDoan.isNotEmpty()) taiNeuKhac(tepDoan, k.getString("sha256_doan_cam"), File(tm, "doan_cam.json"), true)
                // Tuyến có camera chỉ biết số km: để nhắc theo tuyến.
                val tepTuyen = k.optString("tep_tuyen")
                if (tepTuyen.isNotEmpty()) taiNeuKhac(tepTuyen, k.getString("sha256_tuyen"), File(tm, "tuyen.json"), true)
            } catch (e: Exception) {
                loi.add("$ma: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        return KetQua(ten, soCam, ml.optString("cap_nhat_luc"), loi.takeIf { it.isNotEmpty() }?.joinToString("; "), coMoi)
    }

    private fun taiNeuKhac(duongDan: String, sha: String, dich: File, duocTaiNang: Boolean) {
        if (dich.exists() && bam(dich.readBytes()) == sha) return
        val cu7Ngay = dich.exists() && System.currentTimeMillis() - dich.lastModified() > 7L * 24 * 3600 * 1000
        if (dich.exists() && !duocTaiNang && !cu7Ngay && dich.name.endsWith(".gz")) return
        val du = tai(goc + duongDan)
        if (bam(du) != sha) throw IllegalStateException("tệp ${dich.name} tải về bị hỏng")
        val tam = File(dich.parentFile, dich.name + ".tam")
        tam.writeBytes(du)
        if (!tam.renameTo(dich)) { dich.delete(); tam.renameTo(dich) }
        coMoi = true
    }

    /** Đọc mọi tỉnh đã có trên máy thành một kho. */
    fun docTatCa(): KhoDuLieu {
        // Gom danh sách rồi mới lập chỉ mục một lần: nạp nhanh hơn, đỡ tốn bộ nhớ.
        val cam0 = ArrayList<Camera>(); val td0 = ArrayList<DoanDuong>(); val bc0 = ArrayList<DiemCam>()
        val tr0 = ArrayList<Tram>(); val dc0 = ArrayList<DoanCam>(); val ly0 = ArrayList<DiemLuuY>()
        val tc0 = ArrayList<TuyenCam>()
        for (tm in thuMuc.listFiles()?.filter { it.isDirectory }.orEmpty()) {
            val cam = File(tm, "camera.json").takeIf { it.exists() }?.let {
                try { DocDuLieu.camera(it.readText()) } catch (e: Exception) { emptyList() }
            }.orEmpty()
            val td = File(tm, "toc_do.json.gz").takeIf { it.exists() }?.let {
                try { DocDuLieu.tocDo(it.readBytes()) } catch (e: Exception) { emptyList() }
            }.orEmpty()
            val bc = File(tm, "bien_cam.json").takeIf { it.exists() }?.let {
                try { DocBienCam.doc(it.readText()) } catch (e: Exception) { emptyList() }
            }.orEmpty()
            val chuTram = File(tm, "tram.json").takeIf { it.exists() }?.let { try { it.readText() } catch (e: Exception) { null } }
            val tr = chuTram?.let { try { DocTramDuong.tram(it) } catch (e: Exception) { emptyList() } }.orEmpty()
            val ly = chuTram?.let { try { DocLuuY.doc(it) } catch (e: Exception) { emptyList() } }.orEmpty()
            val dc = File(tm, "doan_cam.json").takeIf { it.exists() }?.let {
                try { DocTramDuong.doanCam(it.readText()) } catch (e: Exception) { emptyList() }
            }.orEmpty()
            File(tm, "tuyen.json").takeIf { it.exists() }?.let {
                try { tc0 += DocTuyenCam.doc(it.readText()) } catch (e: Exception) { }
            }
            cam0 += cam; td0 += td; bc0 += bc; tr0 += tr; dc0 += dc; ly0 += ly
        }
        return KhoDuLieu(cam0, td0, bc0, tr0, dc0, ly0, tc0)
    }

    /** Lúc máy chủ làm ra bản dữ liệu đang có trên máy (null nếu chưa có). */
    fun lucCapNhat(): String? = try {
        JSONObject(File(thuMuc, "muc_luc.json").readText()).optString("cap_nhat_luc").ifEmpty { null }
    } catch (e: Exception) { null }

    private fun tai(url: String): ByteArray {
        val k = URL(url + "?t=" + System.currentTimeMillis() / 600_000).openConnection() as HttpURLConnection
        k.connectTimeout = 15_000; k.readTimeout = 60_000
        k.setRequestProperty("User-Agent", "Muoi-app")
        try {
            if (k.responseCode != 200) throw IllegalStateException("máy chủ trả mã ${k.responseCode}")
            return k.inputStream.use { it.readBytes() }
        } finally { k.disconnect() }
    }

    private fun bam(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}

/** Phép đo khoảng cách nhỏ (dưới vài km) bằng mặt phẳng xấp xỉ: đủ chính xác, chạy rất nhanh. */
object HinhHoc {
    private const val M_MOI_DO_VI = 110_540.0
    private const val M_MOI_DO_KINH = 111_320.0

    fun khoangCach(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val y = (lat2 - lat1) * M_MOI_DO_VI
        val x = (lon2 - lon1) * M_MOI_DO_KINH * cos(Math.toRadians((lat1 + lat2) / 2))
        return Math.hypot(x, y)
    }

    /** Hướng từ điểm 1 tới điểm 2, độ (0 = Bắc, 90 = Đông). */
    fun huong(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val y = (lat2 - lat1) * M_MOI_DO_VI
        val x = (lon2 - lon1) * M_MOI_DO_KINH * cos(Math.toRadians((lat1 + lat2) / 2))
        return (Math.toDegrees(Math.atan2(x, y)) + 360) % 360
    }

    /** Độ lệch giữa hai hướng, 0..180. */
    fun lech(a: Double, b: Double): Double { val d = Math.abs(a - b) % 360; return if (d > 180) 360 - d else d }

    /** Điểm trên đoạn thẳng AB gần điểm đã cho nhất. */
    fun chieu(lat: Double, lon: Double, aLat: Double, aLon: Double, bLat: Double, bLon: Double): Pair<Double, Double> {
        val kx = M_MOI_DO_KINH * cos(Math.toRadians(lat))
        val dx = (bLon - aLon) * kx; val dy = (bLat - aLat) * M_MOI_DO_VI
        val dd = dx * dx + dy * dy
        val t = if (dd == 0.0) 0.0 else (((lon - aLon) * kx * dx + (lat - aLat) * M_MOI_DO_VI * dy) / dd).coerceIn(0.0, 1.0)
        return (aLat + (bLat - aLat) * t) to (aLon + (bLon - aLon) * t)
    }

    /** Khoảng cách từ điểm tới đoạn thẳng AB (mét) và hướng của AB. */
    fun toiDoan(lat: Double, lon: Double, aLat: Double, aLon: Double, bLat: Double, bLon: Double): Pair<Double, Double> {
        val kx = M_MOI_DO_KINH * cos(Math.toRadians(lat))
        val ax = (aLon - lon) * kx; val ay = (aLat - lat) * M_MOI_DO_VI
        val bx = (bLon - lon) * kx; val by = (bLat - lat) * M_MOI_DO_VI
        val dx = bx - ax; val dy = by - ay
        val dd = dx * dx + dy * dy
        val t = if (dd == 0.0) 0.0 else (-(ax * dx + ay * dy) / dd).coerceIn(0.0, 1.0)
        val px = ax + t * dx; val py = ay + t * dy
        val h = (Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360
        return Math.hypot(px, py) to h
    }
}
