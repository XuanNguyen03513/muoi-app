package vn.muoi.troly

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/** Một điểm tìm được (điểm đến). */
data class DiaDiem(val ten: String, val diaChi: String, val lat: Double, val lon: Double)

/** Một camera nằm trên tuyến, kèm quãng đường tính từ đầu tuyến tới nó. */
class CameraTrenTuyen(val camera: Camera, val cachDauM: Double)

/** Một tuyến đường từ điểm đi tới điểm đến. */
class Tuyen(
    val quangDuongM: Double,
    val thoiGianS: Double,
    val lat: DoubleArray,
    val lon: DoubleArray,
    val qua: String,                         // tên vài con đường chính đi qua
    val cameras: List<CameraTrenTuyen> = emptyList(),
    /** Cây xăng, trạm sạc, trạm dừng nghỉ dọc tuyến. */
    val trams: List<TramTrenTuyen> = emptyList(),
    /** Đoạn cấm ô tô (thường theo giờ) mà tuyến đi qua. */
    val doanCamOTo: List<DoanCam> = emptyList(),
) {
    fun kemCamera(ds: List<CameraTrenTuyen>) = Tuyen(quangDuongM, thoiGianS, lat, lon, qua, ds, trams, doanCamOTo)
    fun kemTram(ds: List<TramTrenTuyen>, cam: List<DoanCam>) = Tuyen(quangDuongM, thoiGianS, lat, lon, qua, cameras, ds, cam)
}

/**
 * Tìm địa chỉ và tính tuyến đường bằng hai dịch vụ mở, miễn phí, không cần khóa:
 *  - Photon (photon.komoot.io): gợi ý địa điểm khi đang gõ.
 *  - Nominatim (nominatim.openstreetmap.org): tìm đúng địa chỉ đầy đủ khi bấm Tìm (tối đa 1 lần/giây).
 *  - OSRM (router.project-osrm.org): tính tuyến cho ô tô trên dữ liệu OpenStreetMap,
 *    tự tránh các chỗ cấm rẽ, cấm quay đầu, đường một chiều mà bản đồ đã ghi.
 * Cần có mạng. Phần đọc kết quả tách riêng để thử được trên máy tính.
 */
object TimDuong {
    private const val TEN_APP = "Muoi/1.0 (tro ly lai xe ca nhan)"
    /** Khung bao Việt Nam: chỉ tìm trong nước. */
    private const val KHUNG_VN = "102.1,8.4,109.5,23.4"

    fun timDiaDiem(chu: String, ganLat: Double?, ganLon: Double?): List<DiaDiem> {
        val q = URLEncoder.encode(chu.trim(), "UTF-8")
        var url = "https://photon.komoot.io/api/?q=$q&limit=8&bbox=$KHUNG_VN"
        if (ganLat != null && ganLon != null) url += "&lat=$ganLat&lon=$ganLon"
        return docDiaDiem(tai(url))
    }

    /** Lần gọi Nominatim gần nhất: máy chủ miễn phí này chỉ cho tối đa 1 lần mỗi giây. */
    @Volatile private var lucGoiNominatim = 0L

    /**
     * Tìm đúng một địa chỉ đầy đủ (bấm nút Tìm trên bàn phím) bằng Nominatim.
     * Bản đồ mở ở Việt Nam hầu như chưa có số nhà, nên bỏ số nhà, tổ dân phố đi rồi tìm đường/ngõ;
     * không thấy thì thử bớt dần các phần của địa chỉ.
     */
    /** Lúc Nominatim không kết nối được (một số nhà mạng ở Việt Nam chặn): 10 phút sau mới thử lại. */
    @Volatile private var lucNominatimLoi = 0L

    fun timChinhXac(chu: String, ganLat: Double?, ganLon: Double?): List<DiaDiem> {
        val (cach, soNha) = cachThuDiaChi(chu)
        if (System.currentTimeMillis() - lucNominatimLoi > 10 * 60_000L) {
            try {
                for (q in cach) {
                    val cho = 1100 - (System.currentTimeMillis() - lucGoiNominatim)
                    if (cho > 0) Thread.sleep(cho)
                    var url = "https://nominatim.openstreetmap.org/search?format=jsonv2&countrycodes=vn&limit=6" +
                        "&accept-language=vi&q=" + URLEncoder.encode(q, "UTF-8")
                    if (ganLat != null && ganLon != null) {
                        // Ưu tiên (không bắt buộc) kết quả gần xe trong vòng khoảng 50 km.
                        url += "&viewbox=${ganLon - 0.5},${ganLat + 0.5},${ganLon + 0.5},${ganLat - 0.5}"
                    }
                    lucGoiNominatim = System.currentTimeMillis()
                    val ds = docNominatim(tai(url), soNha)
                    if (ds.isNotEmpty()) return ds
                }
            } catch (e: Exception) {
                lucNominatimLoi = System.currentTimeMillis()
            }
        }
        // Nominatim không có kết quả hoặc bị chặn: tìm bằng Photon theo các cách viết rút gọn.
        return timChinhXacPhoton(chu, ganLat, ganLon)
    }

    /**
     * Tìm địa chỉ đầy đủ bằng Photon: Photon không hiểu số nhà, tổ, ngõ, tên quận cũ, nên chỉ đưa tên đường
     * kèm từng phần còn lại (phường/xã, quận, thành phố). Chỉ giữ kết quả có đúng tên đường đã gõ,
     * để không ra "cao tốc Hưng Yên" khi gõ "đường Yên Bình".
     */
    fun timChinhXacPhoton(chu: String, ganLat: Double?, ganLon: Double?): List<DiaDiem> {
        var soLanHoi = 0
        var soLanLoi = 0
        var loiMang: Exception? = null
        for (muc in mucTimPhoton(chu)) {
            val gop = ArrayList<DiaDiem>()
            for (q in muc.cach) {
                if (soLanHoi >= 10) break
                soLanHoi++
                val ds = try { timDiaDiem(q, ganLat, ganLon) } catch (e: Exception) {
                    // Máy chủ miễn phí có lúc từ chối khi hỏi dồn dập: chờ một chút rồi hỏi lại một lần.
                    try { Thread.sleep(1500); timDiaDiem(q, ganLat, ganLon) } catch (e2: Exception) { loiMang = e2; soLanLoi++; continue }
                }
                for (d in ds) if (gop.none { HinhHoc.khoangCach(it.lat, it.lon, d.lat, d.lon) < 30 && it.ten == d.ten }) gop.add(d)
                // Đã có kết quả đúng tên thì thôi, không hỏi thêm.
                if (locTheoDuong(gop, muc.chinh, chu, khopHet = muc.khopHet).isNotEmpty()) break
            }
            val hop = locTheoDuong(gop, muc.chinh, chu, khopHet = muc.khopHet)
            if (hop.isNotEmpty()) return hop.map { d ->
                val conThieu = muc.thieu.filterNot { boDau(d.ten).contains(boDau(it)) }
                if (conThieu.isEmpty()) d
                else d.copy(diaChi = "Bản đồ chưa có ${conThieu.joinToString(", ")}, Muối dẫn tới đây · ${d.diaChi}")
            }
        }
        // Không lần hỏi nào được (mất mạng): báo lỗi mạng thay vì báo "không có địa chỉ".
        if (soLanHoi > 0 && soLanLoi == soLanHoi) loiMang?.let { throw it }
        return emptyList()
    }

    /** Một bậc tìm: phần chính (đường, thôn, ga...), các cách hỏi, những phần đứng trước mà bản đồ chưa có. */
    class MucTim(val chinh: String, val cach: List<String>, val thieu: List<String>, val khopHet: Boolean)

    private val DAU_HANH_CHINH = Regex("(?iu)^(xã|phường|thị trấn|thị xã|huyện|quận|tỉnh|thành phố)\\s")

    /**
     * Các bậc tìm, từ cụ thể tới chung: "Công ty may Bắc Hà, thôn Mậu Chử, xã Liêm Hà, Ninh Bình"
     * -> thử "Công ty may Bắc Hà", không có thì "thôn Mậu Chử", rồi "xã Liêm Hà". Không bao giờ chỉ tìm tỉnh/thành phố.
     */
    fun mucTimPhoton(chu: String): List<MucTim> {
        val (cach, soNha) = cachThuDiaChi(chu)
        if (cach.isEmpty()) return emptyList()
        var phan = cach[0].split(", ").map { it.trim() }.filter { it.isNotEmpty() }
        val thieu0 = ArrayList<String>()
        if (soNha != null) thieu0.add("số $soNha")
        val ngo = Regex("(?iu)^((?:ngõ|ngách|hẻm|kiệt)\\s+[\\d/]+[a-z]?)(?:\\s+(.+))?$").find(phan[0])
        if (ngo != null) {
            thieu0.add(ngo.groupValues[1].lowercase())
            val sau = ngo.groupValues[2].trim()
            phan = if (sau.isEmpty()) phan.drop(1) else listOf(sau) + phan.drop(1)
        }
        val ra = ArrayList<MucTim>()
        val cuoi = if (phan.size == 1) 0 else phan.size - 2
        for (k in 0..cuoi) {
            val chinh = phan[k]
            val sau = phan.drop(k + 1)
            val c = LinkedHashSet<String>()
            sau.firstOrNull()?.let { c.add("$chinh, $it") }
            if (sau.size >= 2) { c.add("$chinh, ${sau.last()}"); c.add("$chinh, ${sau[sau.size - 2]}") }
            c.add(chinh)
            val thieu = thieu0 + phan.take(k)
            // Đường phố (bậc đầu): kết quả chứa tên là được. Thôn, xã, phường...: phải đúng tên.
            val khopHet = k > 0 || DAU_HANH_CHINH.containsMatchIn(chinh + " ")
            ra.add(MucTim(chinh, c.toList(), thieu, khopHet))
        }
        return ra
    }

    /** Bậc đầu của mucTimPhoton, để thử: (các cách hỏi, tên đường chính, phần bản đồ có thể chưa có). */
    fun cachThuPhoton(chu: String): Triple<List<String>, String, List<String>> {
        val m = mucTimPhoton(chu).firstOrNull() ?: return Triple(emptyList(), "", emptyList())
        return Triple(m.cach, m.chinh, m.thieu)
    }

    /** Bỏ dấu, chữ thường: "Đường Yên Bình" -> "duong yen binh". */
    fun boDau(chu: String): String =
        java.text.Normalizer.normalize(chu.replace('đ', 'd').replace('Đ', 'D'), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "").lowercase().replace(Regex("\\s+"), " ").trim()

    /** Tên đường bỏ chữ "đường", "phố": "đường Yên Bình" -> "yen binh". */
    fun loiTenDuong(chu: String): String =
        boDau(chu).replace(Regex("^(duong|pho|d\\.|dg|thon|xom|ap|ban|lang|khu pho|khu|to dan pho|tdp|ga|xa|phuong|thi tran|thi xa|huyen|quan|tinh|thanh pho|cong ty|cty)\\s+"), "").trim()

    /** Chỉ giữ kết quả có tên đường đã gõ; kết quả cùng phường/quận/thành phố đã gõ thì xếp trước. */
    fun locTheoDuong(ds: List<DiaDiem>, duong: String, chuGoc: String, khopHet: Boolean = false): List<DiaDiem> {
        val loi = loiTenDuong(duong)
        if (loi.length < 3) return ds
        val goc = boDau(chuGoc)
        return ds.filter { if (khopHet) loiTenDuong(it.ten) == loi else (" " + boDau(it.ten) + " ").contains(" $loi ") }
            .sortedByDescending { d ->
                val diem = d.diaChi.split(",").map { boDau(it) }.filter { it.length >= 3 }.count { goc.contains(it) }
                diem * 10 + (if (loiTenDuong(d.ten) == loi) 1 else 0)
            }
    }

    /** Chữ gõ vào trông như địa chỉ đầy đủ (có dấu phẩy, có số nhà/ngõ/đường...): tự tìm đúng địa chỉ luôn. */
    fun laDiaChiDayDu(chu: String): Boolean {
        val t = chu.trim()
        if (!t.contains(',')) return false
        return Regex("(?iu)(^\\s*(số|sn|nhà)?\\s*\\d)|(ngõ|ngách|hẻm|kiệt|đường|phố|phường|xã|quận|huyện|thị trấn|tổ)").containsMatchIn(t)
    }

    /** Các cách viết địa chỉ để thử lần lượt, và số nhà đã bỏ ra (nếu có). */
    fun cachThuDiaChi(chu: String): Pair<List<String>, String?> {
        var phan = chu.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            .map {
                it.replace(Regex("^(?iu)p\\.\\s*"), "Phường ")
                    .replace(Regex("^(?iu)q\\.\\s*"), "Quận ")
                    .replace(Regex("^(?iu)(tp\\.?|thành phố)\\s+"), "")
                    .trim()
            }
            .filterNot { Regex("(?iu)^(việt nam|vietnam|vn)$").matches(it) }
            .filterNot { Regex("(?iu)^(tổ dân phố|tổ|tdp|khu phố|kp)(\\s.*)?$").matches(it) }
        var soNha: String? = null
        if (phan.isNotEmpty()) {
            val m = Regex("^(?iu)(?:số nhà|số|sn|nhà)?\\s*(\\d+[a-z]?(?:/\\d+[a-z]?)*)(?:\\s+(.*))?$").find(phan[0])
            if (m != null) {
                soNha = m.groupValues[1]
                val conLai = m.groupValues[2].trim()
                phan = if (conLai.isEmpty()) phan.drop(1) else listOf(conLai) + phan.drop(1)
            }
        }
        val cach = LinkedHashSet<String>()
        if (phan.isNotEmpty()) {
            cach.add(phan.joinToString(", "))
            if (phan.size >= 3) cach.add(phan.first() + ", " + phan.last())
            // "Ngõ 66 Yên Bình" -> thử thêm "Yên Bình, …"; "Ngõ 66" đứng riêng -> bỏ phần ngõ.
            val ngo = Regex("(?iu)^(ngõ|ngách|hẻm|kiệt)\\s+[\\d/]+[a-z]?(?:\\s+(.+))?$").find(phan[0])
            if (ngo != null && phan.size >= 2) {
                val duong = ngo.groupValues[2].trim()
                cach.add((if (duong.isEmpty()) phan.drop(1) else listOf(duong) + phan.drop(1)).joinToString(", "))
            }
            if (phan.size >= 2) cach.add(phan.first())
        }
        return cach.toList() to soNha
    }

    fun docNominatim(json: String, soNhaDaBo: String?): List<DiaDiem> {
        val ds = JSONArray(json)
        val ra = ArrayList<DiaDiem>()
        for (i in 0 until ds.length()) {
            val o = ds.getJSONObject(i)
            val day = o.optString("display_name", "").split(",").map { it.trim() }
                .filter { it.isNotEmpty() && it != "Việt Nam" && !Regex("^\\d{5,6}$").matches(it) }
            val ten = o.optString("name", "").ifEmpty { day.firstOrNull() ?: "" }
            if (ten.isEmpty()) continue
            var diaChi = day.filter { it != ten }.distinct().joinToString(", ")
            if (soNhaDaBo != null) diaChi = "Bản đồ chưa có số $soNhaDaBo, Muối dẫn tới đường này · $diaChi"
            ra.add(DiaDiem(ten, diaChi, o.getString("lat").toDouble(), o.getString("lon").toDouble()))
        }
        return ra
    }

    fun timTuyen(tuLat: Double, tuLon: Double, denLat: Double, denLon: Double): List<Tuyen> =
        timTuyen(listOf(tuLat to tuLon, denLat to denLon))

    /**
     * Tuyến đi qua lần lượt các điểm (lat, lon): điểm đầu, các điểm dừng, điểm cuối.
     * Có điểm dừng thì máy chủ chỉ đưa ra một tuyến (không có tuyến khác để chọn).
     */
    fun timTuyen(diem: List<Pair<Double, Double>>): List<Tuyen> {
        val toaDo = diem.joinToString(";") { "${it.second},${it.first}" }
        val khac = if (diem.size == 2) "alternatives=3" else "alternatives=false"
        val url = "https://router.project-osrm.org/route/v1/driving/$toaDo?$khac&overview=full&geometries=polyline&steps=true"
        return docTuyen(tai(url))
    }

    fun docDiaDiem(json: String): List<DiaDiem> {
        val ds = JSONObject(json).optJSONArray("features") ?: return emptyList()
        val ra = ArrayList<DiaDiem>()
        for (i in 0 until ds.length()) {
            val f = ds.getJSONObject(i)
            val p = f.optJSONObject("properties") ?: continue
            // Bỏ đường sắt, công trình đang xây, đường điện…: không phải chỗ ô tô đi tới.
            // (Riêng nhà ga thì giữ: "Ga Vũ Ẻn" là chỗ ô tô tới được.)
            val laGa = p.optString("osm_key") == "railway" && p.optString("osm_value") in setOf("station", "halt")
            if (!laGa && p.optString("osm_key") in setOf("railway", "power", "waterway", "boundary") ||
                p.optString("osm_value") == "construction") continue
            val toaDo = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            val soNha = p.optString("housenumber", "")
            val duong = p.optString("street", "")
            val ten = p.optString("name", "").ifEmpty { listOf(soNha, duong).filter { it.isNotEmpty() }.joinToString(" ") }
            if (ten.isEmpty()) continue
            val diaChi = listOf(
                if (p.optString("name", "").isNotEmpty()) listOf(soNha, duong).filter { it.isNotEmpty() }.joinToString(" ") else "",
                p.optString("district", ""), p.optString("city", ""),
            ).filter { it.isNotEmpty() && it != ten }.distinct().joinToString(", ")
            ra.add(DiaDiem(ten, diaChi, toaDo.getDouble(1), toaDo.getDouble(0)))
        }
        return ra
    }

    fun docTuyen(json: String): List<Tuyen> {
        val g = JSONObject(json)
        if (g.optString("code") != "Ok") throw IllegalStateException(g.optString("message", g.optString("code")))
        val ds = g.getJSONArray("routes")
        val ra = ArrayList<Tuyen>()
        for (i in 0 until ds.length()) {
            val r = ds.getJSONObject(i)
            val (la, lo) = DocDuLieu.giaiMaPolyline(r.getString("geometry"))
            ra.add(
                Tuyen(
                    r.getDouble("distance"), r.getDouble("duration"),
                    DoubleArray(la.size) { la[it] / 1e5 }, DoubleArray(lo.size) { lo[it] / 1e5 },
                    tenDuongChinh(r.optJSONArray("legs")),
                )
            )
        }
        return ra
    }

    /** Ba con đường đi dài nhất trên tuyến, theo thứ tự đi qua. */
    private fun tenDuongChinh(legs: JSONArray?): String {
        val dai = LinkedHashMap<String, Double>()
        if (legs != null) for (i in 0 until legs.length()) {
            val steps = legs.getJSONObject(i).optJSONArray("steps") ?: continue
            for (j in 0 until steps.length()) {
                val s = steps.getJSONObject(j)
                val ten = s.optString("name", "").ifEmpty { s.optString("ref", "") }
                if (ten.isNotEmpty()) dai[ten] = (dai[ten] ?: 0.0) + s.optDouble("distance", 0.0)
            }
        }
        val ba = dai.entries.sortedByDescending { it.value }.take(3).map { it.key }.toSet()
        return dai.keys.filter { it in ba }.joinToString(" → ")
    }

    /**
     * Các camera nằm sát tuyến (cách đường đi không quá [tamM] mét), xếp theo thứ tự sẽ gặp.
     * Camera chỉ được tính một lần, ở chỗ tuyến đi gần nó nhất.
     */
    fun cameraTrenTuyen(t: Tuyen, kho: KhoDuLieu, tamM: Double = 35.0): List<CameraTrenTuyen> {
        val tot = HashMap<String, Pair<Double, Double>>()   // id -> (cách tuyến, cách đầu tuyến)
        val theoId = HashMap<String, Camera>()
        var cong = 0.0
        for (i in 1 until t.lat.size) {
            val aLa = t.lat[i - 1]; val aLo = t.lon[i - 1]; val bLa = t.lat[i]; val bLo = t.lon[i]
            val dai = HinhHoc.khoangCach(aLa, aLo, bLa, bLo)
            // Đoạn thẳng dài (đường cao tốc) thì hỏi nhiều điểm dọc đoạn, để không sót camera.
            val soDiem = 1 + (dai / 800).toInt()
            val ganDoan = (0..soDiem).flatMap { k ->
                val f = k.toDouble() / soDiem
                kho.cameraGan(aLa + (bLa - aLa) * f, aLo + (bLo - aLo) * f)
            }.distinct()
            for (c in ganDoan) {
                val (cach, _) = HinhHoc.toiDoan(c.lat, c.lon, aLa, aLo, bLa, bLo)
                if (cach > tamM) continue
                val doc = cong + minOf(dai, HinhHoc.khoangCach(aLa, aLo, c.lat, c.lon))
                val cu = tot[c.id]
                if (cu == null || cach < cu.first) { tot[c.id] = cach to doc; theoId[c.id] = c }
            }
            cong += dai
        }
        return tot.map { (id, v) -> CameraTrenTuyen(theoId.getValue(id), v.second) }.sortedBy { it.cachDauM }
    }

    /** Khoảng cách ngắn nhất từ một điểm tới tuyến (mét). */
    fun cachTuyen(t: Tuyen, lat: Double, lon: Double): Double = viTriTrenTuyen(t, lat, lon).first

    /** (cách tuyến bao xa, đã đi được bao nhiêu mét tính từ đầu tuyến), theo đoạn tuyến gần xe nhất. */
    fun viTriTrenTuyen(t: Tuyen, lat: Double, lon: Double): Pair<Double, Double> {
        var min = Double.MAX_VALUE; var daDi = 0.0; var cong = 0.0
        for (i in 1 until t.lat.size) {
            val aLa = t.lat[i - 1]; val aLo = t.lon[i - 1]
            val dai = HinhHoc.khoangCach(aLa, aLo, t.lat[i], t.lon[i])
            val d = HinhHoc.toiDoan(lat, lon, aLa, aLo, t.lat[i], t.lon[i]).first
            if (d < min) { min = d; daDi = cong + minOf(dai, HinhHoc.khoangCach(aLa, aLo, lat, lon)) }
            cong += dai
        }
        return min to daDi
    }

    /** Tổng chiều dài đường vẽ của tuyến (mét). */
    fun chieuDai(t: Tuyen): Double {
        var c = 0.0
        for (i in 1 until t.lat.size) c += HinhHoc.khoangCach(t.lat[i - 1], t.lon[i - 1], t.lat[i], t.lon[i])
        return c
    }

    private fun tai(url: String): String {
        val kn = URL(url).openConnection() as HttpURLConnection
        kn.connectTimeout = 15_000
        kn.readTimeout = 20_000
        kn.setRequestProperty("User-Agent", TEN_APP)
        try {
            val ma = kn.responseCode
            val luong = if (ma in 200..299) kn.inputStream else kn.errorStream
            val chu = luong?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (ma !in 200..299 && !chu.trimStart().startsWith("{")) throw java.io.IOException("Máy chủ báo lỗi $ma")
            return chu
        } finally {
            kn.disconnect()
        }
    }
}

/** 9100 m → "9,1 km"; 850 m → "850 m". */
fun chuKm(m: Double): String =
    if (m < 1000) "${(m / 10).roundToInt() * 10} m"
    else String.format(Locale.US, if (m < 100_000) "%.1f km" else "%.0f km", m / 1000).replace('.', ',')

/** Vị trí camera trên tuyến: 2300 m → "2,3". */
fun chuKmNgan(m: Double): String = String.format(Locale.US, "%.1f", m / 1000).replace('.', ',')

/** 854 giây → "14 phút"; 4000 giây → "1 giờ 7 phút". */
fun chuPhut(giay: Double): String {
    val phut = maxOf(1, (giay / 60).roundToInt())
    return if (phut < 60) "$phut phút" else "${phut / 60} giờ" + (if (phut % 60 > 0) " ${phut % 60} phút" else "")
}

