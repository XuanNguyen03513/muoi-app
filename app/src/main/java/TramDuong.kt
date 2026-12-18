package vn.muoi.troly

import org.json.JSONObject

/** Cây xăng (loai = "xang"), trạm sạc ô tô điện ("sac"), trạm dừng nghỉ ("dung_nghi"). hang trống = bản đồ chưa ghi hãng. */
class Tram(
    val id: String,
    val loai: String,
    val ten: String,
    val hang: String,
    val lat: Double,
    val lon: Double,
    val coXang: Boolean = false,
) {
    val laPetrolimex get() = hang == "Petrolimex"

    /** Tên ngắn để hiện và để nói, ví dụ "Petrolimex", "cây xăng PVOIL", "trạm sạc VinFast". */
    fun tenNgan(): String = when (loai) {
        "xang" -> if (hang.isNotEmpty()) (if (hang == "Petrolimex") "Petrolimex" else "cây xăng $hang")
            else if (ten.isNotEmpty()) ten else "cây xăng (chưa rõ hãng)"
        "sac" -> "trạm sạc" + (if (hang.isNotEmpty()) " $hang" else "")
        else -> if (ten.isNotEmpty()) ten else "trạm dừng nghỉ"
    }
}

/** Một trạm nằm dọc tuyến, kèm quãng đường tính từ đầu tuyến tới nó. */
class TramTrenTuyen(val tram: Tram, val cachDauM: Double)

/**
 * Đoạn cấm vượt (loai = "cam_vuot") hoặc đoạn cấm ô tô ("cam_o_to").
 * chieu = 1: chỉ cấm theo chiều vẽ (điểm đầu -> điểm cuối); 0: cấm cả hai chiều.
 */
class DoanCam(
    val id: String,
    val loai: String,
    val gio: List<IntArray>?,
    val chieu: Int,
    val ten: String,
    val la: DoubleArray,
    val lo: DoubleArray,
) {
    val congDon: DoubleArray = DoubleArray(la.size).also {
        for (i in 1 until la.size) it[i] = it[i - 1] + HinhHoc.khoangCach(la[i - 1], lo[i - 1], la[i], lo[i])
    }
    val tong get() = congDon.last()
    private val luat = LuatCam(loai, gio, "")
    fun apDung(thu: Int?, phut: Int?) = luat.apDung(thu, phut)
    fun denPhut(thu: Int?, phut: Int?) = luat.denPhut(thu, phut)
}

object DocTramDuong {
    fun tram(chu: String): List<Tram> {
        val ds = JSONObject(chu).getJSONArray("tram")
        return (0 until ds.length()).mapNotNull { i ->
            val o = ds.getJSONObject(i)
            val loai = o.optString("loai")
            if (loai !in setOf("xang", "sac", "dung_nghi")) null
            else Tram(o.getString("id"), loai, o.optString("ten"), o.optString("hang"),
                o.getDouble("lat"), o.getDouble("lon"), o.optBoolean("co_xang", false))
        }
    }

    fun doanCam(chu: String): List<DoanCam> {
        val ds = JSONObject(chu).getJSONArray("doan")
        val ra = ArrayList<DoanCam>(ds.length())
        for (i in 0 until ds.length()) {
            val o = ds.getJSONObject(i)
            val loai = o.optString("loai")
            if (loai != "cam_vuot" && loai != "cam_o_to") continue
            val (la, lo) = DocDuLieu.giaiMaPolyline(o.getString("duong"))
            if (la.size < 2) continue
            val g = o.optJSONArray("gio")
            val gio = g?.let { a -> (0 until a.length()).map { k -> a.getJSONArray(k).let { x -> intArrayOf(x.getInt(0), x.getInt(1), x.getInt(2)) } } }
            ra.add(DoanCam(o.getString("id"), loai, gio, o.optInt("chieu", 0), o.optString("ten"),
                DoubleArray(la.size) { la[it] / 1e5 }, DoubleArray(lo.size) { lo[it] / 1e5 }))
        }
        return ra
    }
}

/** Trạm và đoạn cấm trên một tuyến đã tính. */
object TramTrenDuong {
    /** Trạm cách tuyến không quá 250 m (cây xăng, trạm sạc) hoặc 150 m (trạm dừng nghỉ), xếp theo thứ tự gặp. */
    fun tramTrenTuyen(t: Tuyen, kho: KhoDuLieu): List<TramTrenTuyen> {
        if (kho.tram.isEmpty()) return emptyList()
        // Trên cao tốc, cây xăng ở đường bên dưới / đường gom thì xe không vào được:
        // chỉ tính trạm dừng nghỉ và cây xăng, trạm sạc nằm trong trạm dừng nghỉ (cách dưới 500 m).
        val dungNghi = kho.tram.filter { it.loai == "dung_nghi" }
        fun trongDungNghi(c: Tram) = c.loai == "dung_nghi" ||
            dungNghi.any { HinhHoc.khoangCach(c.lat, c.lon, it.lat, it.lon) < 500 }
        val tot = HashMap<String, Pair<Double, Double>>()
        val theoId = HashMap<String, Tram>()
        var cong = 0.0
        for (i in 1 until t.lat.size) {
            val aLa = t.lat[i - 1]; val aLo = t.lon[i - 1]; val bLa = t.lat[i]; val bLo = t.lon[i]
            val dai = HinhHoc.khoangCach(aLa, aLo, bLa, bLo)
            val soDiem = 1 + (dai / 800).toInt()
            val gan = (0..soDiem).flatMap { k ->
                val f = k.toDouble() / soDiem
                kho.tramGan(aLa + (bLa - aLa) * f, aLo + (bLo - aLo) * f)
            }.distinct()
            for (c in gan) {
                val (cach, _) = HinhHoc.toiDoan(c.lat, c.lon, aLa, aLo, bLa, bLo)
                if (cach > (if (c.loai == "dung_nghi") 150.0 else 250.0)) continue
                val doc = cong + minOf(dai, HinhHoc.khoangCach(aLa, aLo, c.lat, c.lon))
                if (!trongDungNghi(c)) {
                    val f = if (dai > 0) (doc - cong) / dai else 0.0
                    if (laCaoToc(kho, aLa + (bLa - aLa) * f, aLo + (bLo - aLo) * f)) continue
                }
                val cu = tot[c.id]
                if (cu == null || cach < cu.first) { tot[c.id] = cach to doc; theoId[c.id] = c }
            }
            cong += dai
        }
        return tot.map { (id, v) -> TramTrenTuyen(theoId.getValue(id), v.second) }.sortedBy { it.cachDauM }
    }

    /** Đoạn gần điểm này nhất có thuộc cao tốc (cả nhánh lên xuống) không. */
    fun gocCaoToc(kho: KhoDuLieu, la: Double, lo: Double): Boolean {
        var gan = 10.0; var r = false
        for (d in kho.doanGan(la, lo)) for (i in 1 until d.lat.size) {
            val m = HinhHoc.toiDoan(la, lo, d.lat[i - 1] / 1e5, d.lon[i - 1] / 1e5, d.lat[i] / 1e5, d.lon[i] / 1e5).first
            if (m < gan) { gan = m; r = d.loaiDuong == 0 }
        }
        return r
    }

    /** Điểm trên tuyến có nằm trên làn chính đường cao tốc không (theo gói tốc độ; không có gói thì coi là không). */
    fun laCaoToc(kho: KhoDuLieu, la: Double, lo: Double): Boolean {
        var gan = 20.0; var caoToc = false
        for (d in kho.doanGan(la, lo)) {
            for (i in 1 until d.lat.size) {
                val m = HinhHoc.toiDoan(la, lo, d.lat[i - 1] / 1e5, d.lon[i - 1] / 1e5, d.lat[i] / 1e5, d.lon[i] / 1e5).first
                if (m < gan) { gan = m; caoToc = d.loaiDuong == 0 && !d.laNhanh }
            }
        }
        return caoToc
    }
    /** Đoạn cấm ô tô mà tuyến đi qua (thường là cấm theo giờ, vì máy tính đường đã tránh đoạn cấm cả ngày). */
    fun doanCamOToTrenTuyen(t: Tuyen, kho: KhoDuLieu): List<DoanCam> {
        if (kho.doanCam.isEmpty()) return emptyList()
        val ra = LinkedHashMap<String, DoanCam>()
        val trung = HashMap<String, Int>()
        for (i in 1 until t.lat.size) {
            val aLa = t.lat[i - 1]; val aLo = t.lon[i - 1]; val bLa = t.lat[i]; val bLo = t.lon[i]
            val dai = HinhHoc.khoangCach(aLa, aLo, bLa, bLo)
            val soDiem = 1 + (dai / 40).toInt()
            for (k in 0..soDiem) {
                val f = k.toDouble() / soDiem
                val la = aLa + (bLa - aLa) * f; val lo = aLo + (bLo - aLo) * f
                for (d in kho.doanCamGan(la, lo)) {
                    if (d.loai != "cam_o_to" || d.id in ra) continue
                    var gan = Double.MAX_VALUE
                    for (j in 1 until d.la.size) gan = minOf(gan, HinhHoc.toiDoan(la, lo, d.la[j - 1], d.lo[j - 1], d.la[j], d.lo[j]).first)
                    // Phải có ít nhất 3 điểm (khoảng 80 m) của tuyến nằm sát đoạn cấm, để không tính chỗ chỉ cắt ngang.
                    if (gan < 8) { val n = (trung[d.id] ?: 0) + 1; trung[d.id] = n; if (n >= 3) ra[d.id] = d }
                }
            }
        }
        return ra.values.toList()
    }
}

/**
 * Nhắc khi xe đi vào đoạn cấm vượt (ngay đầu đoạn) và khi xe đi vào đường cấm ô tô (đang trong giờ cấm).
 * Phải khớp đúng đường, đúng chiều, 2–3 lần vị trí liên tiếp và xe đang tiến dọc đoạn, để không nhắc nhầm
 * cho đường song song hay đường cắt ngang. Mỗi đoạn nhắc một lần; xe đi xa hơn 1 km thì quên.
 */
class NhacDoanCam(private val kho: KhoDuLieu) {
    private val daNhac = HashMap<String, DoanCam>()
    private var khop = HashMap<String, Pair<Int, Double>>()      // id -> (số lần khớp liên tiếp, vị trí dọc đoạn lần trước)

    /** Đoạn cấm xe đang đi bên trong và số mét còn lại, để hiện lên màn hình. */
    var dangTrong: Pair<DoanCam, Int>? = null; private set

    fun xuLy(d: Diem, coHuong: Boolean): SuKien.VaoDoanCam? {
        daNhac.values.removeAll { HinhHoc.khoangCach(d.lat, d.lon, it.la[0], it.lo[0]) > 1000 + it.tong &&
            HinhHoc.khoangCach(d.lat, d.lon, it.la.last(), it.lo.last()) > 1000 }
        if (!coHuong || d.huong == null) { khop.clear(); dangTrong = null; return null }
        var trong: Pair<DoanCam, Int>? = null
        val moi = HashMap<String, Pair<Int, Double>>()
        var ra: SuKien.VaoDoanCam? = null
        for (c in kho.doanCamGan(d.lat, d.lon)) {
            if (!c.apDung(d.thu, d.phut)) continue
            val chiu = (if (c.loai == "cam_o_to") 10.0 else 15.0) + minOf(d.saiSoM, if (c.loai == "cam_o_to") 15.0 else 20.0)
            val (doc, xuoi) = viTri(c, d, chiu) ?: continue
            // Đường cấm ô tô cả ngày là ngõ nhỏ, lối đi bộ, làn xe máy: xe chạy trên 45 km/h thì chắc chắn không ở đó.
            if (c.loai == "cam_o_to" && c.gio == null && (d.tocDoKmh ?: 0.0) > 45) continue
            if (c.loai == "cam_o_to" && !chacDangTrenDuongCam(c, d)) continue
            val (n0, docTruoc) = khop[c.id] ?: (0 to Double.NaN)
            // Xe phải tiến dọc đoạn (theo chiều đang đi) so với lần trước.
            val tien = docTruoc.isNaN() || (if (xuoi) doc > docTruoc else doc < docTruoc)
            val n = if (tien) n0 + 1 else 1
            moi[c.id] = n to doc
            if (n >= 2 && (trong == null || c.loai == "cam_o_to")) trong = c to (if (xuoi) c.tong - doc else doc).toInt()
            if (c.id in daNhac) continue
            val canKhop = if (c.loai != "cam_o_to") 2 else if (c.gio == null) 8 else 3
            if (n < canKhop) continue
            val tuDau = if (xuoi) doc else c.tong - doc
            if (c.loai == "cam_vuot" && tuDau > 150) { daNhac[c.id] = c; continue }   // đã đi giữa đoạn từ trước: không nhắc
            if (ra == null || c.loai == "cam_o_to") {
                val conLai = (if (xuoi) c.tong - doc else doc).toInt()
                ra = SuKien.VaoDoanCam(c, conLai, c.denPhut(d.thu, d.phut))
            }
        }
        khop = moi
        dangTrong = trong
        ra?.let { daNhac[it.doan.id] = it.doan }
        return ra
    }

    /**
     * Đường cấm ô tô hay nằm sát đường ô tô (làn xe máy trên cầu Thăng Long cách làn ô tô 1–2 m).
     * Có đường ô tô khác chạy sát bên thì coi như xe đang ở đường đó, không báo: báo nhầm "cấm ô tô" trên cầu rất nguy hiểm.
     */
    private fun chacDangTrenDuongCam(c: DoanCam, d: Diem): Boolean {
        if (kho.doan.isEmpty()) return true
        fun cachCam(la: Double, lo: Double) = (1 until c.la.size).minOf { HinhHoc.toiDoan(la, lo, c.la[it - 1], c.lo[it - 1], c.la[it], c.lo[it]).first }
        val cach = cachCam(d.lat, d.lon)
        for (x in kho.doanGan(d.lat, d.lon)) for (i in 1 until x.lat.size) {
            val aLa = x.lat[i - 1] / 1e5; val aLo = x.lon[i - 1] / 1e5; val bLa = x.lat[i] / 1e5; val bLo = x.lon[i] / 1e5
            val (m, h) = HinhHoc.toiDoan(d.lat, d.lon, aLa, aLo, bLa, bLo)
            if (m > cach + 10) continue
            val l = HinhHoc.lech(d.huong!!, h)
            if (minOf(l, 180 - l) > 35) continue
            if (c.gio == null && x.loaiDuong <= 3) return false                     // sát đường lớn: gần như chắc là làn xe máy bên cạnh
            val (pLa, pLo) = HinhHoc.chieu(d.lat, d.lon, aLa, aLo, bLa, bLo)
            if (cachCam(pLa, pLo) > 3 && m < cach + 5) return false                 // đường khác, không phải chính đường cấm này
        }
        return true
    }

    /** (vị trí dọc đoạn tính từ điểm đầu, xe đi xuôi chiều vẽ?) nếu xe đang ở trên đoạn và đúng chiều; ngược lại null. */
    private fun viTri(c: DoanCam, d: Diem, chiu: Double): Pair<Double, Boolean>? {
        val hg = d.huong ?: return null
        var tot = Double.MAX_VALUE; var ra: Pair<Double, Boolean>? = null
        for (i in 1 until c.la.size) {
            val (m, h) = HinhHoc.toiDoan(d.lat, d.lon, c.la[i - 1], c.lo[i - 1], c.la[i], c.lo[i])
            if (m > chiu || m >= tot) continue
            val xuoi = HinhHoc.lech(hg, h) <= 35
            val nguoc = c.chieu == 0 && HinhHoc.lech(hg, (h + 180) % 360) <= 35
            if (!xuoi && !nguoc) continue
            tot = m
            val dai = c.congDon[i] - c.congDon[i - 1]
            ra = (c.congDon[i - 1] + minOf(dai, HinhHoc.khoangCach(c.la[i - 1], c.lo[i - 1], d.lat, d.lon))) to xuoi
        }
        return ra
    }
}

/** Mô tả khung giờ cấm ngắn gọn để hiện: " (6:00–9:00, 16:00–19:00)". */
object MoTaGio {
    fun ngan(gio: List<IntArray>?): String {
        if (gio.isNullOrEmpty()) return ""
        fun g(p: Int) = "${p / 60}:" + (p % 60).toString().padStart(2, '0')
        val ds = gio.map { g(it[1]) + "–" + g(it[2]) }.distinct()
        val ngay = if (gio.all { it[0] == 127 }) "" else if (gio.all { it[0] == 31 }) " thứ 2–6" else " vài ngày"
        return " (" + ds.joinToString(", ") + ngay + ")"
    }
}

/** Trường học (loai = "truong") hoặc chợ ("cho"). r = bán kính khu đất, mét. */
class DiemLuuY(val id: String, val loai: String, val ten: String, val lat: Double, val lon: Double, val r: Int) {
    /** Giờ cần nhắc: trường thứ Hai–thứ Bảy 6:00–18:00; chợ hằng ngày 5:00–19:00. Không biết giờ thì vẫn nhắc. */
    fun dangDong(thu: Int?, phut: Int?): Boolean {
        if (thu == null || phut == null) return true
        return if (loai == "truong") thu <= 5 && phut in 360 until 1080 else phut in 300 until 1140
    }
}

object DocLuuY {
    fun doc(chu: String): List<DiemLuuY> {
        val ds = JSONObject(chu).optJSONArray("luu_y") ?: return emptyList()
        return (0 until ds.length()).mapNotNull { i ->
            val o = ds.getJSONObject(i)
            val loai = o.optString("loai")
            if (loai != "truong" && loai != "cho") null
            else DiemLuuY(o.getString("id"), loai, o.optString("ten"), o.getDouble("lat"), o.getDouble("lon"), o.optInt("r", 0))
        }
    }
}

/**
 * Nhắc trường học, chợ phía trước: 500 m (xe dưới 60 km/h) hoặc 1 km (từ 60 km/h).
 * Chỉ nhắc chỗ nằm trong hành lang phía trước đầu xe (lệch ngang không quá 50 m cộng bán kính khu đất, tối đa 150 m),
 * khoảng cách phải đang giảm 2 lần liên tiếp. Mỗi chỗ nhắc một lần; trong 300 m quanh chỗ vừa nhắc không nhắc chỗ cùng loại nữa.
 * Xe ra xa hơn 1,5 km thì quên, lần sau quay lại vẫn được nhắc.
 */
class NhacLuuY(private val kho: KhoDuLieu) {
    companion object { const val TOC_DO_NHAC = 35.0 }
    private val daNhac = HashMap<String, DiemLuuY>()
    private var truoc = HashMap<String, Double>()
    private var giam = HashMap<String, Int>()
    private var lucNoi = Long.MIN_VALUE / 2

    fun xuLy(d: Diem, coHuong: Boolean): SuKien.LuuYPhiaTruoc? {
        daNhac.values.removeAll { HinhHoc.khoangCach(d.lat, d.lon, it.lat, it.lon) > 1500 }
        val hg = d.huong
        if (!coHuong || hg == null) { truoc.clear(); giam.clear(); return null }
        val tam = if ((d.tocDoKmh ?: 0.0) >= 60) 1000.0 else 500.0
        val moiTruoc = HashMap<String, Double>(); val moiGiam = HashMap<String, Int>()
        var tot: Pair<DiemLuuY, Double>? = null
        for (p in kho.luuYGan(d.lat, d.lon)) {
            val m = HinhHoc.khoangCach(d.lat, d.lon, p.lat, p.lon)
            if (m > tam + 200) continue
            moiTruoc[p.id] = m
            val g = if ((truoc[p.id] ?: Double.MAX_VALUE) > m + 1) (giam[p.id] ?: 0) + 1 else 0
            moiGiam[p.id] = g
            if (p.id in daNhac || m > tam || g < 2 || !p.dangDong(d.thu, d.phut)) continue
            val lech = HinhHoc.lech(hg, HinhHoc.huong(d.lat, d.lon, p.lat, p.lon))
            if (lech > 60) continue
            val ngang = m * Math.sin(Math.toRadians(lech))
            if (ngang > 50 + minOf(p.r, 150)) continue
            if (daNhac.values.any { it.loai == p.loai && HinhHoc.khoangCach(it.lat, it.lon, p.lat, p.lon) < 300 }) { daNhac[p.id] = p; continue }
            if (tot == null || m < tot.second) tot = p to m
        }
        truoc = moiTruoc; giam = moiGiam
        val (p, m) = tot ?: return null
        // Nội thành gần như chỗ nào cũng có trường: xe đang chậm thì không cần nhắc, và hai lần nhắc cách nhau ít nhất 2 phút.
        // Chưa nhắc thì chưa đánh dấu: xe tăng tốc mà trường còn ở phía trước thì vẫn được nhắc.
        if ((d.tocDoKmh ?: 0.0) < TOC_DO_NHAC || d.lucMs - lucNoi in 0 until 120_000) return null
        lucNoi = d.lucMs
        daNhac[p.id] = p
        return SuKien.LuuYPhiaTruoc(p, m.toInt())
    }
}
