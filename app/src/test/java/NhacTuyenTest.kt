package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

class NhacTuyenTest {
    private val la0 = 21.0; private val lo0 = 105.8; private val mDo = 110_540.0
    /** Tuyến thẳng hướng Bắc dài 45 km, chỉ có hai điểm đầu cuối (cạnh rất dài). */
    private fun ql(ma: String = "ql2", ten: String = "Quốc lộ 2", so: Int = 50) = TuyenCam(ma, ten, so,
        listOf(intArrayOf((la0 * 1e5).toInt(), ((la0 + 45_000 / mDo) * 1e5).toInt()) to intArrayOf((lo0 * 1e5).toInt(), (lo0 * 1e5).toInt())))
    private fun chay(dc: DongCo, den: Double, kmh: Double = 60.0, lechDong: Double = 0.0, t0: Long = 0, tu: Double = 0.0): List<Pair<Double, SuKien>> {
        val ra = ArrayList<Pair<Double, SuKien>>(); var m = tu; var t = t0
        while (m < den) {
            dc.xuLy(Diem(la0 + m / mDo, lo0 + lechDong / 103_900, kmh, 0.0, t, 5.0)).forEach { ra.add(m to it) }
            m += kmh / 3.6; t += 1000
        }
        return ra
    }
    private fun nhac(ds: List<Pair<Double, SuKien>>) = ds.filter { it.second is SuKien.TrenTuyenCamera }.map { it.first }

    @Test fun diTrenTuyen_nhacSau300m_roiMoi20km() {
        val dc = DongCo(KhoDuLieu(emptyList(), emptyList(), tuyenCam = listOf(ql())))
        val n = nhac(chay(dc, 44_000.0))
        assertEquals("$n", 3, n.size)
        assertTrue("$n", n[0] in 280.0..360.0 && n[1] - n[0] in 19_900.0..20_200.0)
        assertTrue(dc.tinhHinh.tuyenCam!!.startsWith("Quốc lộ 2"))
    }

    @Test fun tuyenItCamera_nhacMotLan() =
        assertEquals(1, nhac(chay(DongCo(KhoDuLieu(emptyList(), emptyList(), tuyenCam = listOf(ql(so = 1)))), 44_000.0)).size)

    @Test fun duongSongSong100m_khongNhac() =
        assertEquals(0, nhac(chay(DongCo(KhoDuLieu(emptyList(), emptyList(), tuyenCam = listOf(ql()))), 5_000.0, lechDong = 100.0)).size)

    @Test fun catNgang_khongNhac() {
        val dc = DongCo(KhoDuLieu(emptyList(), emptyList(), tuyenCam = listOf(ql())))
        var x = -1000.0; var t = 0L; var n = 0
        while (x < 1000) { n += dc.xuLy(Diem(la0 + 5000 / mDo, lo0 + x / 103_900, 40.0, 90.0, t, 5.0)).count { it is SuKien.TrenTuyenCamera }; x += 11.1; t += 1000 }
        assertEquals(0, n)
    }

    @Test fun haiTuyenTrungNhau_nhacCachNhau1Phut() {
        val dc = DongCo(KhoDuLieu(emptyList(), emptyList(), tuyenCam = listOf(ql(), ql("ql37", "Quốc lộ 37", 2))))
        val n = chay(dc, 5_000.0).filter { it.second is SuKien.TrenTuyenCamera }
        assertEquals(listOf("ql2", "ql37"), n.map { (it.second as SuKien.TrenTuyenCamera).tuyen.ma })
        assertTrue(n[1].first - n[0].first >= 60 * 60 / 3.6 - 20)
    }

    @Test fun cauNoi_dungVaRo() {
        val cn = CauNoi()
        assertEquals("Quốc lộ 2 có nhiều camera phạt nguội, em chưa biết đúng chỗ nào. Anh giữ đúng tốc độ nhé.", cn.tuyenCamera(SuKien.TrenTuyenCamera(ql())))
        assertTrue(cn.tuyenCamera(SuKien.TrenTuyenCamera(ql("ct:x", "Cao tốc PV - CG", 9))).startsWith("Cao tốc này có nhiều"))
        cn.cheDo = CheDo.HAI_HUOC
        assertTrue(cn.tuyenCamera(SuKien.TrenTuyenCamera(ql(so = 1))).startsWith("bố cu Hải ơi, Quốc lộ 2 có camera"))
    }

    @Test fun cameraDay_cauSauNganLai_nhungVanBaoDu() {
        val cn = CauNoi()
        fun noi(loai: String, tin: String, t: Long) = cn.cho(SuKien.CameraPhiaTruoc(Camera("c", la0, lo0, loai, tin, ""), 200, 2), t)
        assertTrue(noi("giam_sat", "cao", 1000).chu.contains("đúng làn"))
        val ngan = noi("giam_sat", "cao", 30_000)
        assertEquals("Camera phạt nguội, 200 mét.", ngan.chu); assertEquals(3, ngan.uuTien)
        assertTrue(noi("toc_do", "cao", 31_000).chu.contains("giữ tốc độ"))          // loại khác: nói đủ
        assertTrue(noi("giam_sat", "thap", 32_000).chu.contains("chưa chắc chắn"))   // điểm chưa chắc: vẫn nói rõ
        assertTrue(noi("giam_sat", "cao", 95_000).chu.contains("đúng làn"))
    }

    @Test fun lanRe_loiDanChiNoiMotLan() {
        val cn = CauNoi()
        val diem = DiemCam("t", la0, lo0, doubleArrayOf(la0 - 0.01, la0), doubleArrayOf(lo0, lo0), "Phố Thử", emptyList(), listOf("left", "through", "through"))
        fun noi(t: Long) = cn.cho(SuKien.NgaTuPhiaTruoc(diem, 300, emptyList(), listOf("left", "through", "through"), null), t).chu
        assertTrue(noi(1_000_000).contains("tránh làn đó"))
        val sau = noi(1_060_000)
        assertTrue(sau, sau.contains("chỉ rẽ trái") && !sau.contains("tránh"))
        assertTrue(noi(1_300_000).contains("tránh làn đó"))
    }

    @Test fun docTep_boTuyenKhongCoHinh() {
        val ds = DocTuyenCam.doc("""{"tuyen":[{"ma":"ql2","ten":"Quốc lộ 2","so_vi_tri":5,"hinh":["_p~iF~ps|U_ulLnnqC"]},{"ma":"x","ten":"X","so_vi_tri":1,"hinh":[]},{"ma":"y","ten":"Y","so_vi_tri":1}]}""")
        assertEquals(listOf("ql2"), ds.map { it.ma })
    }

    /** Ra vùng thiếu dữ liệu lần thứ hai trong cùng chuyến: phải nói lại. */
    @Test fun vungThieuCamera_noiLaiKhiRaLanHai() {
        val cam = Camera("c", la0 + 30_000 / mDo, lo0 + 300 / 103_900.0, "giam_sat", "cao", "")
        val dc = DongCo(KhoDuLieu(listOf(cam), emptyList()))
        val n = chay(dc, 60_000.0, 90.0).filter { it.second is SuKien.VungThieu }.map { it.first }
        assertEquals("$n", 2, n.size)
    }

    /** Đang trên cao, có đường bên dưới: camera đèn đỏ được nói là của đường bên dưới; đi đường dưới thì nói như thường. */
    @Test fun denDoDuoiDuongTrenCao() {
        fun duong(loai: Int, gh: Int, lechM: Double) = DoanDuong(loai, gh, 1, gh, IntArray(41) { ((la0 + it * 100 / mDo) * 1e5).toInt() }, IntArray(41) { Math.round((lo0 + lechM / 103_900) * 1e5).toInt() })
        val cam = Camera("c", la0 + 2000 / mDo, lo0, "den_do", "cao", "")
        val tren = chay(DongCo(KhoDuLieu(listOf(cam), listOf(duong(0, 100, 0.0), duong(1, 60, 6.0)))), 2500.0, 80.0)
            .map { it.second }.filterIsInstance<SuKien.CameraPhiaTruoc>().filter { it.buoc <= 2 }
        assertTrue(tren.isNotEmpty() && tren.all { it.oDuongDuoi } && CauNoi().camera(tren[0]).contains("đường bên dưới"))
        val duoi = chay(DongCo(KhoDuLieu(listOf(cam), listOf(duong(1, 60, 0.0)))), 2500.0, 50.0)
            .map { it.second }.filterIsInstance<SuKien.CameraPhiaTruoc>().filter { it.buoc <= 2 }
        assertTrue(duoi.isNotEmpty() && duoi.none { it.oDuongDuoi })
    }

    /** Dữ liệu thật: Quốc lộ 2 ở Phú Thọ, Tuyên Quang và các cao tốc phải có hình. */
    @Test fun duLieuThat_coHinhTuyen() {
        val tm = System.getenv("MUOI_DAY_DU")?.let { File(it) }
        Assume.assumeTrue("không có dữ liệu thật", tm != null && File(tm, "phu-tho/tuyen.json").exists())
        for (t in listOf("ha-noi", "ninh-binh", "phu-tho", "tuyen-quang")) {
            val ds = DocTuyenCam.doc(File(tm, "$t/tuyen.json").readText())
            println("Lái thử: tuyến có camera $t: " + ds.joinToString { "${it.ten} (${it.soViTri} chỗ, ${"%.0f".format(it.hinh.sumOf { (a, b) -> (1 until a.size).sumOf { i -> HinhHoc.khoangCach(a[i - 1] / 1e5, b[i - 1] / 1e5, a[i] / 1e5, b[i] / 1e5) } } / 1000)} km)" })
            if (t == "phu-tho" || t == "tuyen-quang") assertTrue(t, ds.any { it.ma == "ql2" })
        }
    }
}
