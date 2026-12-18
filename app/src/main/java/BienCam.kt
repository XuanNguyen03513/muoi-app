package vn.muoi.troly

import org.json.JSONObject

/**
 * Biển cấm rẽ / cấm quay đầu / cấm đi thẳng ở một ngã tư.
 * gio: null = cấm cả ngày; có thì mỗi phần tử là [bit ngày (bit 0 = thứ Hai), phút bắt đầu, phút kết thúc].
 */
class LuatCam(val loai: String, val gio: List<IntArray>?, val vao: String) {
    /** Có đang áp dụng không. Biển theo giờ mà không biết giờ thì coi như không áp dụng. */
    fun apDung(thu: Int?, phut: Int?): Boolean {
        val g = gio ?: return true
        if (thu == null || phut == null) return false
        return g.any { (it[0] shr thu) and 1 == 1 && phut >= it[1] && phut < it[2] }
    }

    /** Phút kết thúc của khung giờ cấm đang áp dụng (null nếu cấm cả ngày). */
    fun denPhut(thu: Int?, phut: Int?): Int? {
        val g = gio ?: return null
        if (thu == null || phut == null) return null
        return g.firstOrNull { (it[0] shr thu) and 1 == 1 && phut >= it[1] && phut < it[2] }?.get(2)
    }
}

/**
 * Một ngã tư nhìn theo MỘT chiều đi vào: đoạn đường dẫn vào (theo chiều xe chạy, điểm cuối là ngã tư),
 * các biển cấm và mũi tên làn (từ trái sang phải).
 */
class DiemCam(
    val id: String,
    val lat: Double,
    val lon: Double,
    val laDuong: DoubleArray,
    val loDuong: DoubleArray,
    val ten: String,
    val cam: List<LuatCam>,
    val lan: List<String>?,
) {
    /** Quãng đường cộng dồn tới từng điểm của đoạn dẫn vào. */
    val congDon: DoubleArray = DoubleArray(laDuong.size).also {
        for (i in 1 until laDuong.size) it[i] = it[i - 1] + HinhHoc.khoangCach(laDuong[i - 1], loDuong[i - 1], laDuong[i], loDuong[i])
    }
    val tong get() = congDon.last()
}

object DocBienCam {
    private val LOAI = setOf(
        "no_left_turn", "no_right_turn", "no_u_turn", "no_straight_on",
        "only_left_turn", "only_right_turn", "only_straight_on", "only_u_turn",
    )

    fun doc(chu: String): List<DiemCam> {
        val ds = JSONObject(chu).getJSONArray("diem")
        val ra = ArrayList<DiemCam>(ds.length())
        for (i in 0 until ds.length()) {
            val o = ds.getJSONObject(i)
            val (la, lo) = DocDuLieu.giaiMaPolyline(o.getString("duong"))
            if (la.size < 2) continue
            val cam = ArrayList<LuatCam>()
            val mc = o.optJSONArray("cam")
            if (mc != null) for (j in 0 until mc.length()) {
                val c = mc.getJSONObject(j)
                val loai = c.optString("loai")
                if (loai !in LOAI) continue
                val g = c.optJSONArray("gio")
                val gio = g?.let { a -> (0 until a.length()).map { k -> a.getJSONArray(k).let { x -> intArrayOf(x.getInt(0), x.getInt(1), x.getInt(2)) } } }
                cam.add(LuatCam(loai, gio, c.optString("vao", "")))
            }
            val ml = o.optJSONArray("lan")
            // Bản đồ ghi ngược (làn ngoài cùng bên phải "chỉ rẽ trái"): bỏ, không hướng dẫn sai làn.
            val lan = ml?.let { a -> (0 until a.length()).map { a.getString(it) } }?.takeUnless(MoTaNgaTu::lanVoLy)
            ra.add(
                DiemCam(
                    o.getString("id"), o.getDouble("lat"), o.getDouble("lon"),
                    DoubleArray(la.size) { la[it] / 1e5 }, DoubleArray(lo.size) { lo[it] / 1e5 },
                    o.optString("ten", ""), cam, lan,
                )
            )
        }
        return ra
    }
}

/**
 * Nhắc trước ngã tư: khi xe đang chạy trên đúng đoạn dẫn vào, đúng chiều, còn khoảng 300 m
 * (400 m nếu trên 60 km/h) thì nhắc biển cấm đang áp dụng và làn nào chỉ để rẽ.
 * Mỗi ngã tư nhắc một lần; xe đi xa hơn 1 km thì quên, lần sau đi qua lại nhắc.
 */
class NhacNgaTu(private val kho: KhoDuLieu) {
    private val daNhac = HashMap<String, DiemCam>()
    private var lanKhop = HashMap<String, Int>()

    /** Ngã tư xe đang đi tới (đã có biển cấm hoặc mũi tên làn) và số mét còn lại, để hiện lên màn hình. */
    var dangToi: Pair<DiemCam, Int>? = null; private set

    private val tang = HashMap<String, Boolean>()
    private var vuaNoi: Pair<String, DiemCam>? = null
    /** Đoạn dẫn vào ngã tư này có nằm trên cao tốc / đường trên cao không. */
    private fun laCaoToc(c: DiemCam) = tang.getOrPut(c.id) {
        val n = c.laDuong.size
        TramTrenDuong.gocCaoToc(kho, (c.laDuong[n - 1] + c.laDuong[n - 2]) / 2, (c.loDuong[n - 1] + c.loDuong[n - 2]) / 2)
    }

    /** trenCao: xe đang trên cao tốc/đường trên cao (null = chưa rõ). Ngã tư ở tầng đường khác thì không nhắc. */
    fun xuLy(d: Diem, coHuong: Boolean, trenCao: Boolean? = null): SuKien.NgaTuPhiaTruoc? {
        dangToi = null
        daNhac.values.removeAll { HinhHoc.khoangCach(d.lat, d.lon, it.lat, it.lon) > 1000 }
        if (!coHuong || d.huong == null) { lanKhop.clear(); return null }
        val tocDo = d.tocDoKmh ?: 0.0
        val nguong = if (tocDo > 60) 400.0 else 300.0
        val chiu = 20.0 + minOf(d.saiSoM, 25.0)
        val moi = HashMap<String, Int>()
        var ketQua: SuKien.NgaTuPhiaTruoc? = null
        var tot: Pair<DiemCam, Double>? = null
        for (c in kho.bienCamGan(d.lat, d.lon)) {
            val conLai = conLai(c, d, chiu) ?: continue
            if (trenCao != null && laCaoToc(c) != trenCao) continue
            val cam = c.cam.filter { it.apDung(d.thu, d.phut) }
            if (cam.isEmpty() && (c.lan == null || MoTaNgaTu.lanChiRe(c.lan).first.isEmpty())) continue   // không có gì để nói
            val n = (lanKhop[c.id] ?: 0) + 1
            moi[c.id] = n
            if (tot == null || conLai < tot.second) tot = c to conLai
            if (c.id in daNhac || n < 2 || conLai > nguong || conLai < 40) continue
            if (ketQua == null || conLai < ketQua.khoangCachM) {
                val den = cam.mapNotNull { it.denPhut(d.thu, d.phut) }.minOrNull()
                ketQua = SuKien.NgaTuPhiaTruoc(c, conLai.toInt(), cam, c.lan, den)
            }
        }
        lanKhop = moi
        tot?.let { dangToi = it.first to it.second.toInt() }
        val kq = ketQua ?: return null
        daNhac[kq.diem.id] = kq.diem
        // Một ngã tư lớn thường có hai, ba nút trên bản đồ: cùng nội dung và sát nhau thì chỉ nói một lần.
        val chu = (if (kq.cam.isEmpty()) "" else MoTaNgaTu.moTaCam(kq.cam, kq.diem.ten)) + "|" + (kq.lan?.let { MoTaNgaTu.lanChiRe(it).first.joinToString() } ?: "")
        val trung = vuaNoi?.let { (c, dt) -> c == chu && HinhHoc.khoangCach(dt.lat, dt.lon, kq.diem.lat, kq.diem.lon) < (if (kq.cam.isEmpty()) 150 else 60) } ?: false
        vuaNoi = chu to kq.diem
        return if (trung) null else kq
    }

    /** Số mét còn lại tới ngã tư nếu xe đang ở trên đoạn dẫn vào và đúng chiều; ngược lại null. */
    private fun conLai(c: DiemCam, d: Diem, chiu: Double): Double? {
        var tot = Double.MAX_VALUE; var daDi = 0.0
        for (i in 1 until c.laDuong.size) {
            val (m, h) = HinhHoc.toiDoan(d.lat, d.lon, c.laDuong[i - 1], c.loDuong[i - 1], c.laDuong[i], c.loDuong[i])
            if (m > chiu || HinhHoc.lech(d.huong!!, h) > 40) continue
            if (m < tot) {
                tot = m
                val dai = c.congDon[i] - c.congDon[i - 1]
                daDi = c.congDon[i - 1] + minOf(dai, HinhHoc.khoangCach(c.laDuong[i - 1], c.loDuong[i - 1], d.lat, d.lon))
            }
        }
        if (tot == Double.MAX_VALUE) return null
        val con = c.tong - daDi
        return if (con < 5) null else con
    }
}

/** Đặt tên làn và mô tả làn chỉ để rẽ, dùng chung cho câu nói và màn hình. */
object MoTaNgaTu {
    fun tenCam(loai: String) = when (loai) {
        "no_left_turn" -> "cấm rẽ trái"
        "no_right_turn" -> "cấm rẽ phải"
        "no_u_turn" -> "cấm quay đầu"
        "no_straight_on" -> "cấm đi thẳng"
        "only_left_turn" -> "chỉ được rẽ trái"
        "only_right_turn" -> "chỉ được rẽ phải"
        "only_straight_on" -> "chỉ được đi thẳng"
        else -> "chỉ được quay đầu"
    }

    /** "cấm rẽ trái vào phố X và cấm quay đầu". */
    fun moTaCam(ds: List<LuatCam>, tenDuong: String): String {
        val cau = ds.distinctBy { it.loai }.map { l ->
            val vao = l.vao.takeIf { it.isNotEmpty() && it != tenDuong && ds.count { x -> x.loai == l.loai } == 1 &&
                l.loai in setOf("no_left_turn", "no_right_turn", "no_straight_on") }
            tenCam(l.loai) + (vao?.let { " vào $it" } ?: "")
        }
        return noi(cau)
    }

    private fun huong(x: String): Set<String> =
        x.split(";").map { it.trim() }.filter { it.isNotEmpty() && it != "none" }.toSet().ifEmpty { setOf("through") }

    private fun hanhDong(s: Set<String>): String {
        val ds = ArrayList<String>()
        if (s.any { it.endsWith("left") && !it.startsWith("merge") }) ds.add("rẽ trái")
        if (s.any { it.endsWith("right") && !it.startsWith("merge") }) ds.add("rẽ phải")
        if ("reverse" in s) ds.add("quay đầu")
        return ds.joinToString(" hoặc ").ifEmpty { "rẽ" }
    }

    private fun tenLan(i: Int, n: Int) = when {
        n == 2 -> if (i == 0) "làn trái" else "làn phải"
        i == 0 -> "làn trái cùng"
        i == n - 1 -> "làn phải cùng"
        n == 3 -> "làn giữa"
        else -> "làn thứ ${i + 1} tính từ trái"
    }

    fun lanVoLy(lan: List<String>): Boolean {
        if (lan.size < 2) return false
        val dau = huong(lan.first()); val cuoi = huong(lan.last())
        fun chi(x: Set<String>, phia: String) = x.all { it.endsWith(phia) && !it.startsWith("merge") }
        return (chi(cuoi, "left") && !chi(dau, "left")) || (chi(dau, "right") && !chi(cuoi, "right"))
    }

    private fun soChu(k: Int) = when (k) { 2 -> "hai"; 3 -> "ba"; 4 -> "bốn"; else -> "$k" }

    /** Các câu về làn chỉ để rẽ, ví dụ ["làn trái cùng chỉ rẽ trái"], và tổng số làn như vậy. */
    fun lanChiRe(lan: List<String>): Pair<List<String>, Int> {
        val n = lan.size
        val s = lan.map { huong(it) }
        val ra = ArrayList<String>(); var soLan = 0
        var i = 0
        while (i < n) {
            var j = i
            while (j + 1 < n && s[j + 1] == s[i]) j++
            val tap = s[i]
            if ("through" !in tap && !(tap.all { it.startsWith("merge") })) {
                val k = j - i + 1
                soLan += k
                val ten = when {
                    k == 1 -> tenLan(i, n)
                    i == 0 -> "${soChu(k)} làn bên trái"
                    j == n - 1 -> "${soChu(k)} làn bên phải"
                    else -> "${soChu(k)} làn ở giữa"
                }
                ra.add("$ten chỉ ${hanhDong(tap)}")
            }
            i = j + 1
        }
        return ra to soLan
    }

    /** Dòng ngắn để hiện lên màn hình. */
    fun ngan(c: DiemCam, cam: List<LuatCam>): String {
        val phan = ArrayList<String>()
        if (cam.isNotEmpty()) phan.add(moTaCam(cam, c.ten))
        c.lan?.let { phan.addAll(lanChiRe(it).first) }
        return phan.joinToString(" · ").replaceFirstChar { it.uppercase() }
    }

    fun noi(ds: List<String>) = when (ds.size) {
        0 -> ""
        1 -> ds[0]
        else -> ds.dropLast(1).joinToString(", ") + " và " + ds.last()
    }
}
