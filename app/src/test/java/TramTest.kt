package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Thử trạm xăng, trạm sạc, trạm dừng nghỉ dọc tuyến và nhắc đoạn cấm vượt, cấm ô tô. */
class TramTest {
    private val lat0 = 21.0
    private val lon0 = 105.8
    private val mDo = 110_540.0
    private val mKinh = 111_320.0 * Math.cos(Math.toRadians(lat0))

    /** Đoạn thẳng hướng Bắc từ tuM tới denM (mét tính từ gốc), lệch sang Đông lechM. */
    private fun doanBac(loai: String, tuM: Int, denM: Int, chieu: Int = 0, gio: List<IntArray>? = null, lechM: Double = 0.0): DoanCam {
        val n = (denM - tuM) / 50 + 1
        return DoanCam("d1", loai, gio, chieu, "Đường Thử",
            DoubleArray(n) { lat0 + (tuM + it * 50) / mDo }, DoubleArray(n) { lon0 + lechM / mKinh })
    }

    private fun chay(kho: KhoDuLieu, tuM: Int, denM: Int, kmh: Double, thu: Int? = 0, phut: Int? = 600): List<Pair<Int, SuKien.VaoDoanCam>> {
        val dc = DongCo(kho)
        val ra = ArrayList<Pair<Int, SuKien.VaoDoanCam>>()
        val chieu = if (denM >= tuM) 1 else -1
        val huong = if (chieu == 1) 0.0 else 180.0
        var m = tuM.toDouble(); var t = 0L
        while ((denM - m) * chieu > 0) {
            for (s in dc.xuLy(Diem(lat0 + m / mDo, lon0, kmh, huong, t, 6.0, thu, phut)))
                if (s is SuKien.VaoDoanCam) ra.add(m.toInt() to s)
            m += kmh / 3.6 * chieu; t += 1000
        }
        return ra
    }

    private fun kho(vararg d: DoanCam) = KhoDuLieu(emptyList(), emptyList(), emptyList(), emptyList(), d.toList())

    @Test fun camVuot_nhacMotLan_ngayDauDoan() {
        val ev = chay(kho(doanBac("cam_vuot", 300, 1500)), 0, 2000, 50.0)
        assertEquals(1, ev.size)
        val (m, s) = ev[0]
        assertTrue("nhắc ở mét $m", m in 300..380)
        val cau = CauNoi().doanCam(s)
        println("Đoạn cấm: $cau")
        assertTrue(cau, cau.startsWith("Bắt đầu đoạn cấm vượt, dài khoảng 1200 mét"))
    }

    @Test fun camVuotMotChieu_diNguoc_khongNhac_haiChieu_thiNhac() {
        assertEquals(0, chay(kho(doanBac("cam_vuot", 300, 1500, chieu = 1)), 2000, 0, 50.0).size)
        assertEquals(1, chay(kho(doanBac("cam_vuot", 300, 1500, chieu = 0)), 2000, 0, 50.0).size)
    }

    @Test fun duongSongSong_hoacCatNgang_khongNhac() {
        assertEquals(0, chay(kho(doanBac("cam_vuot", 300, 1500, lechM = 45.0)), 0, 2000, 50.0).size)
        assertEquals(0, chay(kho(doanBac("cam_o_to", 300, 1500, lechM = 30.0)), 0, 2000, 30.0).size)
        // Đường cấm ô tô chạy theo hướng Đông, cắt ngang đường xe đi.
        val ngang = DoanCam("n1", "cam_o_to", null, 0, "Ngõ Ngang",
            DoubleArray(20) { lat0 + 800 / mDo }, DoubleArray(20) { lon0 + (-500 + it * 50) / mKinh })
        assertEquals(0, chay(kho(ngang), 0, 2000, 30.0).size)
    }

    @Test fun daOGiuaDoanCamVuot_khongNhac() {
        assertEquals(0, chay(kho(doanBac("cam_vuot", 0, 1500)), 600, 1400, 50.0).size)
    }

    @Test fun camOToTheoGio_chiNhacTrongGio() {
        val gio = listOf(intArrayOf(31, 360, 540))      // thứ Hai–thứ Sáu, 6:00–9:00
        assertEquals(0, chay(kho(doanBac("cam_o_to", 300, 900, gio = gio)), 0, 1200, 30.0, thu = 0, phut = 600).size)
        assertEquals(0, chay(kho(doanBac("cam_o_to", 300, 900, gio = gio)), 0, 1200, 30.0, thu = 6, phut = 420).size)
        val ev = chay(kho(doanBac("cam_o_to", 300, 900, gio = gio)), 0, 1200, 30.0, thu = 0, phut = 420)
        assertEquals(1, ev.size)
        assertEquals(540, ev[0].second.denPhut)
        val cau = CauNoi().doanCam(ev[0].second)
        println("Đoạn cấm: $cau")
        assertTrue(cau, cau == "Anh ơi, Đường Thử cấm ô tô, cấm đến 9 giờ. Anh tìm chỗ quay ra nhé.")
        assertEquals(" (6:00–9:00 thứ 2–6)", MoTaGio.ngan(gio))
    }

    @Test fun tramTrenTuyen_dungThuTu_boTramXa() {
        val n = 101
        val t = Tuyen(5000.0, 300.0, DoubleArray(n) { lat0 + it * 50 / mDo }, DoubleArray(n) { lon0 }, "")
        fun tram(id: String, loai: String, hang: String, bacM: Int, dongM: Int) =
            Tram(id, loai, "", hang, lat0 + bacM / mDo, lon0 + dongM / mKinh)
        val k = KhoDuLieu(emptyList(), emptyList(), emptyList(), listOf(
            tram("a", "xang", "Petrolimex", 3000, 100),
            tram("b", "xang", "", 1000, -200),
            tram("c", "xang", "", 2000, 400),          // cách tuyến 400 m: bỏ
            tram("d", "dung_nghi", "", 4000, 120),
            tram("e", "dung_nghi", "", 4500, 200),     // dừng nghỉ cách 200 m: bỏ
            tram("f", "sac", "VinFast", 500, 30),
        ))
        val ds = TramTrenDuong.tramTrenTuyen(t, k)
        assertEquals(listOf("f", "b", "a", "d"), ds.map { it.tram.id })
        assertEquals(3000.0, ds[2].cachDauM, 30.0)
        assertEquals("Petrolimex", ds[2].tram.tenNgan())
        assertEquals("trạm sạc VinFast", ds[0].tram.tenNgan())
    }

    @Test fun treCaoToc_boCayXangDuongDuoi_giuCayXangTrongTramDungNghi() {
        val n = 101
        val la = DoubleArray(n) { lat0 + it * 50 / mDo }; val lo = DoubleArray(n) { lon0 }
        val t = Tuyen(5000.0, 200.0, la, lo, "")
        // Cả tuyến là cao tốc (loại 0), không phải đường nhánh.
        val caoToc = DoanDuong(0, 120, 1, 120, IntArray(n) { Math.round(la[it] * 1e5).toInt() }, IntArray(n) { Math.round(lo[it] * 1e5).toInt() })
        fun tram(id: String, loai: String, hang: String, bacM: Int, dongM: Int) =
            Tram(id, loai, "", hang, lat0 + bacM / mDo, lon0 + dongM / mKinh)
        val k = KhoDuLieu(emptyList(), listOf(caoToc), emptyList(), listOf(
            tram("duoi", "xang", "Petrolimex", 1000, 80),     // cây xăng đường gom bên dưới: bỏ
            tram("dn", "dung_nghi", "", 3000, 60),
            tram("trong", "xang", "PVOIL", 3100, 90),         // cây xăng trong trạm dừng nghỉ: giữ
        ))
        assertEquals(listOf("dn", "trong"), TramTrenDuong.tramTrenTuyen(t, k).map { it.tram.id })
    }
    // ---------- Dữ liệu thật (chỉ chạy trên máy dựng app, nơi có tải dữ liệu về) ----------

    private fun docThat(): KhoDuLieu? {
        val goc = System.getenv("MUOI_DU_LIEU")?.let { File(it, "tram") } ?: return null
        val tram = ArrayList<Tram>(); val doan = ArrayList<DoanCam>()
        for (tm in goc.listFiles().orEmpty()) {
            File(tm, "tram.json").takeIf { it.length() > 0 }?.let {
                val t = DocTramDuong.tram(it.readText()); tram += t
                println("Trạm: ${tm.name}: ${t.size} trạm · xăng ${t.count { it.loai == "xang" }} " +
                    "(Petrolimex ${t.count { it.laPetrolimex }}) · sạc ${t.count { it.loai == "sac" }} · " +
                    "dừng nghỉ ${t.count { it.loai == "dung_nghi" }} (có xăng ${t.count { it.coXang }})")
            }
            File(tm, "doan_cam.json").takeIf { it.length() > 0 }?.let {
                val d = DocTramDuong.doanCam(it.readText()); doan += d
                println("Đoạn cấm: ${tm.name}: ${d.count { it.loai == "cam_vuot" }} đoạn cấm vượt · " +
                    "${d.count { it.loai == "cam_o_to" && it.gio == null }} cấm ô tô · ${d.count { it.gio != null }} cấm theo giờ")
            }
        }
        if (tram.isEmpty()) return null
        // Gói tốc độ Hà Nội (nếu có), để biết đoạn nào là cao tốc.
        val td = System.getenv("MUOI_DU_LIEU")?.let { File(it, "ha-noi/toc_do.json.gz") }?.takeIf { it.exists() }
            ?.let { DocDuLieu.tocDo(it.readBytes()) }.orEmpty()
        return KhoDuLieu(emptyList(), td, emptyList(), tram, doan)
    }

    /** Lái theo từng đoạn cấm vượt / cấm ô tô thật (cả ngày), bắt đầu trước đầu đoạn 150 m: phải được nhắc. */
    @Test fun duLieuThat_laiQuaDoanCam_duocNhac() {
        val k = docThat()
        Assume.assumeTrue("không có dữ liệu thật", k != null)
        k!!
        assertTrue("quá ít trạm: ${k.tram.size}", k.tram.size > 500)
        val thu = k.doanCam.filter { it.gio == null && it.tong >= 150 }
            .let { ds -> ds.filter { it.loai == "cam_vuot" } + ds.filter { it.loai == "cam_o_to" }.shuffled(java.util.Random(7)).take(300) }
        var duoc = 0; var khongNhac = 0; var nhacNham = 0
        val viDu = ArrayList<String>()
        for (dc in thu) {
            val nh = NhacDoanCam(k)
            val h0 = HinhHoc.huong(dc.la[0], dc.lo[0], dc.la[1], dc.lo[1])
            val kmh = if (dc.loai == "cam_vuot") 50.0 else 25.0
            val buoc = kmh / 3.6
            // Các điểm: 150 m trước đầu đoạn, rồi dọc đoạn.
            val diem = ArrayList<Triple<Double, Double, Double>>()
            var m = -150.0
            while (m < 0) {
                val r = -m
                diem += Triple(dc.la[0] - r * Math.cos(Math.toRadians(h0)) / mDo,
                    dc.lo[0] - r * Math.sin(Math.toRadians(h0)) / (111_320.0 * Math.cos(Math.toRadians(dc.la[0]))), h0)
                m += buoc
            }
            m = 0.0
            while (m < dc.tong - 5) {
                var i = 1
                while (i < dc.la.size - 1 && dc.congDon[i] < m) i++
                val f = ((m - dc.congDon[i - 1]) / (dc.congDon[i] - dc.congDon[i - 1]).coerceAtLeast(0.01)).coerceIn(0.0, 1.0)
                diem += Triple(dc.la[i - 1] + (dc.la[i] - dc.la[i - 1]) * f, dc.lo[i - 1] + (dc.lo[i] - dc.lo[i - 1]) * f,
                    HinhHoc.huong(dc.la[i - 1], dc.lo[i - 1], dc.la[i], dc.lo[i]))
                m += buoc
            }
            var cua = false
            diem.forEachIndexed { j, (la, lo, h) ->
                nh.xuLy(Diem(la, lo, kmh, h, j * 1000L, 6.0, 0, 600), true)?.let { s ->
                    if (s.doan.id == dc.id || s.doan.loai == dc.loai) { if (!cua) { cua = true; if (viDu.size < 4) viDu += CauNoi().doanCam(s) + " [${dc.ten}]" } }
                    else nhacNham++
                }
            }
            if (cua) duoc++ else khongNhac++
        }
        println("Đoạn cấm: lái thử ${thu.size} đoạn thật: nhắc $duoc, không nhắc $khongNhac, nhắc loại khác $nhacNham")
        viDu.forEach { println("Đoạn cấm: ví dụ: $it") }
        assertTrue("chỉ nhắc $duoc/${thu.size}", duoc >= thu.size * 0.9)
    }

    /** Tuyến thật Hà Nội – Ninh Bình (cần mạng): in các trạm dọc tuyến. */
    @Test fun duLieuThat_tramTrenTuyenHaNoiNinhBinh() {
        val k = docThat()
        Assume.assumeTrue("không có dữ liệu thật", k != null)
        val ds = try { TimDuong.timTuyen(20.9800, 105.7900, 20.2540, 105.9750) } catch (e: Exception) { null }
        Assume.assumeTrue("không gọi được máy tính đường", !ds.isNullOrEmpty())
        val t = ds!![0]
        val tr = TramTrenDuong.tramTrenTuyen(t, k!!)
        val xang = tr.filter { it.tram.loai == "xang" }
        println("Trạm: tuyến ${chuKm(t.quangDuongM)} qua ${t.qua}: ${xang.size} cây xăng (${xang.count { it.tram.laPetrolimex }} Petrolimex), " +
            "${tr.count { it.tram.loai == "sac" }} trạm sạc, ${tr.count { it.tram.loai == "dung_nghi" }} trạm dừng nghỉ")
        tr.filter { it.tram.loai == "dung_nghi" || it.tram.laPetrolimex }.take(12).forEach {
            println("Trạm:   km ${chuKmNgan(it.cachDauM)} ${it.tram.tenNgan()}" + (if (it.tram.coXang) " (có xăng)" else ""))
        }
        assertTrue("tuyến dài mà không có cây xăng nào", xang.isNotEmpty())
        val cam = TramTrenDuong.doanCamOToTrenTuyen(t, k)
        println("Trạm: tuyến qua ${cam.size} đoạn cấm ô tô")
    }
}
