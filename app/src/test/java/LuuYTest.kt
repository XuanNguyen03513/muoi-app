package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Thử nhắc sớm tốc độ, vào khu đông dân cư, trường học và chợ phía trước. */
class LuuYTest {
    private val lat0 = 21.0
    private val lon0 = 105.8
    private val mDo = 110_540.0
    private val mKinh = 111_320.0 * Math.cos(Math.toRadians(lat0))

    /** Đường thẳng hướng Bắc dài 6 km, giới hạn gioiHan, cờ co (2 = khu đông dân cư). */
    private fun duong(gioiHan: Int, co: Int = 0, tuM: Int = 0, denM: Int = 6000): DoanDuong {
        val n = (denM - tuM) / 100 + 1
        return DoanDuong(2, gioiHan, co, 50, IntArray(n) { ((lat0 + (tuM + it * 100) / mDo) * 1e5).toInt() }, IntArray(n) { (lon0 * 1e5).toInt() })
    }

    /** Chạy về phía Bắc; tốc độ theo vị trí (mét). Trả về (mét, sự kiện). */
    private fun chay(dc: DongCo, tuM: Int, denM: Int, thu: Int? = 0, phut: Int? = 600, toc: (Double) -> Double): List<Pair<Int, SuKien>> {
        val ra = ArrayList<Pair<Int, SuKien>>()
        var m = tuM.toDouble(); var t = 0L
        while (m < denM) {
            val v = toc(m)
            for (s in dc.xuLy(Diem(lat0 + m / mDo, lon0, v, 0.0, t, 5.0, thu, phut))) ra.add(m.toInt() to s)
            m += v / 3.6; t += 1000
        }
        return ra
    }

    @Test fun sapQuaToc_nhacMotLan_khiToi55TrenDuong60() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duong(60))))
        // 40 km/h tới mét 500, rồi 56 km/h tới mét 2500.
        val ev = chay(dc, 0, 2500) { if (it < 500) 40.0 else 56.0 }
        val sap = ev.filter { it.second is SuKien.SapQuaToc }
        assertEquals(1, sap.size)
        assertTrue("nhắc ở mét ${sap[0].first}", sap[0].first in 500..560)
        assertTrue(ev.none { it.second is SuKien.QuaTocDo })
        val cau = CauNoi().sapQuaToc(sap[0].second as SuKien.SapQuaToc)
        println("Tốc độ: $cau")
        assertEquals("Anh yêu, nhẹ chân ga, sắp quá tốc độ cho phép 60 ki lô mét trên giờ.", cau)
        val khach = CauNoi().apply { coKhach = true }.sapQuaToc(sap[0].second as SuKien.SapQuaToc)
        assertEquals("Sắp quá tốc độ cho phép 60 ki lô mét trên giờ.", khach)
    }

    @Test fun sapQuaToc_giamDuoi50RoiTangLai_thiNhacLai() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duong(60))))
        // 57 km/h 1 km, rồi 45 km/h hơn 2 phút rưỡi, rồi lại 57: nhắc lại (cách lần trước trên 3 phút).
        val ev = chay(dc, 0, 4500) { when { it < 1000 -> 57.0; it < 3000 -> 45.0; else -> 57.0 } }
        assertEquals(2, ev.count { it.second is SuKien.SapQuaToc })
        // Giảm xuống 45 chỉ chốc lát rồi lại 57: chưa đủ 3 phút, không nhắc lại.
        val dc3 = DongCo(KhoDuLieu(emptyList(), listOf(duong(60))))
        val ev3 = chay(dc3, 0, 3000) { when { it < 1000 -> 57.0; it < 1600 -> 45.0; else -> 57.0 } }
        assertEquals(1, ev3.count { it.second is SuKien.SapQuaToc })
        // Dao động 52–58 thì chỉ nhắc một lần.
        val dc2 = DongCo(KhoDuLieu(emptyList(), listOf(duong(60))))
        val ev2 = chay(dc2, 0, 3000) { if ((it / 200).toInt() % 2 == 0) 57.0 else 52.0 }
        assertEquals(1, ev2.count { it.second is SuKien.SapQuaToc })
    }

    /** Đi phố dừng-chạy: đường 50, cứ 40 giây tăng lên 47 rồi phanh về 0, trong 12 phút. */
    @Test fun diPhoDungChay_khongNhacMoiNgaTu() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duong(50, denM = 8000))))
        var m = 0.0; var dem = 0
        for (t in 0 until 720) {
            val pha = t % 40
            val v = when { pha < 10 -> 8.0 + pha * 3.9; pha < 25 -> 47.0; pha < 35 -> 47.0 - (pha - 25) * 3.9; else -> 0.0 }
            dem += dc.xuLy(Diem(lat0 + m / mDo, lon0, v, if (v >= 8) 0.0 else null, t * 1000L, 5.0, 0, 600)).count { it is SuKien.SapQuaToc }
            m += v / 3.6
        }
        println("Tốc độ: đi phố dừng-chạy 12 phút, nhắc sắp quá tốc độ $dem lần")
        assertTrue("nhắc $dem lần", dem in 1..5)
    }

    /** Chạy 90 trên đường 80 (đã bị nhắc), rồi 70 km/h, sang đường 50: nhắc ngay, không chờ 30 giây. */
    @Test fun sangDuongGioiHanThap_nhacNgay() {
        val k = KhoDuLieu(emptyList(), listOf(duong(80, tuM = 0, denM = 2000), duong(50, tuM = 2000, denM = 5000)))
        val ev = chay(DongCo(k), 0, 3000) { if (it < 1980) 90.0 else 70.0 }.filter { it.second is SuKien.QuaTocDo }
        val sau = ev.filter { it.first >= 2000 }
        assertTrue("có nhắc sau khi sang đường 50", sau.isNotEmpty())
        assertEquals(50, (sau[0].second as SuKien.QuaTocDo).gioiHan)
        assertTrue("nhắc ở mét ${sau[0].first}", sau[0].first <= 2120)
    }

    @Test fun vuotDu1kmh_nhacSau2Giay() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duong(60))))
        val ev = chay(dc, 0, 1500) { if (it < 500) 50.0 else 62.0 }
        val qua = ev.filter { it.second is SuKien.QuaTocDo }
        assertTrue(qua.isNotEmpty())
        assertTrue("nhắc ở mét ${qua[0].first}", qua[0].first in 500..560)
    }

    @Test fun vaoKhuDanCu_nhacMotLan_sauKhiDiNgoai2km() {
        val k = KhoDuLieu(emptyList(), listOf(duong(80, co = 0, tuM = 0, denM = 3000), duong(50, co = 2, tuM = 3000, denM = 6000)))
        val ev = chay(DongCo(k), 0, 5500) { 45.0 }.filter { it.second is SuKien.VaoKhuDanCu }
        assertEquals(1, ev.size)
        assertTrue("nhắc ở mét ${ev[0].first}", ev[0].first in 3000..3100)
        val cau = CauNoi().vaoKhuDanCu(ev[0].second as SuKien.VaoKhuDanCu)
        println("Tốc độ: $cau")
        assertEquals("Vào khu đông dân cư, giới hạn 50.", cau)
        // Bắt đầu đi ngay trong khu dân cư: không nhắc.
        val k2 = KhoDuLieu(emptyList(), listOf(duong(50, co = 2)))
        assertEquals(0, chay(DongCo(k2), 0, 3000) { 40.0 }.count { it.second is SuKien.VaoKhuDanCu })
    }

    private fun khoLuuY(vararg p: DiemLuuY) = KhoDuLieu(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), p.toList())
    private fun diem(id: String, loai: String, ten: String, bacM: Int, dongM: Int, r: Int = 40) =
        DiemLuuY(id, loai, ten, lat0 + bacM / mDo, lon0 + dongM / mKinh, r)

    @Test fun truongHoc_nhacTruoc500m_khiChayCham_1kmKhiChayNhanh() {
        val ev = chay(DongCo(khoLuuY(diem("t", "truong", "Trường Tiểu học Thử", 2000, 60))), 0, 2500) { 40.0 }
            .filter { it.second is SuKien.LuuYPhiaTruoc }
        assertEquals(1, ev.size)
        val s = ev[0].second as SuKien.LuuYPhiaTruoc
        assertTrue("nhắc khi còn ${s.khoangCachM} m", s.khoangCachM in 470..500)
        val cau = CauNoi().luuY(s)
        println("Tốc độ: $cau")
        assertEquals("Phía trước khoảng 500 mét có Trường Tiểu học Thử, anh đi chậm.", cau)
        val nhanh = chay(DongCo(khoLuuY(diem("t", "truong", "", 3000, 60))), 0, 3500) { 70.0 }
            .filter { it.second is SuKien.LuuYPhiaTruoc }
        assertEquals(1, nhanh.size)
        assertTrue((nhanh[0].second as SuKien.LuuYPhiaTruoc).khoangCachM in 950..1000)
        assertEquals("Phía trước khoảng 1 ki lô mét có trường học, anh đi chậm.", CauNoi().luuY(nhanh[0].second as SuKien.LuuYPhiaTruoc))
    }

    @Test fun cho_nhacDungCau_vaKhongNhacNgoaiGio() {
        val k = khoLuuY(diem("c", "cho", "Chợ Thử", 2000, -40))
        val ev = chay(DongCo(k), 0, 2500, phut = 420) { 40.0 }.filter { it.second is SuKien.LuuYPhiaTruoc }
        assertEquals(1, ev.size)
        assertEquals("Phía trước khoảng 500 mét có Chợ Thử, đông người, anh đi chậm.", CauNoi().luuY(ev[0].second as SuKien.LuuYPhiaTruoc))
        assertEquals(0, chay(DongCo(k), 0, 2500, phut = 21 * 60) { 40.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
        // Trường: Chủ nhật không nhắc.
        val kt = khoLuuY(diem("t", "truong", "", 2000, 0))
        assertEquals(0, chay(DongCo(kt), 0, 2500, thu = 6) { 40.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
    }

    @Test fun truongDuongSongSong_hoacSauLung_khongNhac() {
        val k = khoLuuY(diem("t", "truong", "", 2000, 300))                // cách đường 300 m
        assertEquals(0, chay(DongCo(k), 0, 2500) { 40.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
        val k2 = khoLuuY(diem("t", "truong", "", 100, 0))                  // đã ở sau lưng
        assertEquals(0, chay(DongCo(k2), 300, 2000) { 40.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
    }

    /** Đang trên cao tốc (hoặc đường trên cao): trường ở dưới không nhắc. */
    @Test fun trenCaoToc_khongNhacTruong() {
        val caoToc = DoanDuong(0, 100, 1, 100, IntArray(61) { ((lat0 + it * 100 / mDo) * 1e5).toInt() }, IntArray(61) { (lon0 * 1e5).toInt() })
        val k = KhoDuLieu(emptyList(), listOf(caoToc), emptyList(), emptyList(), emptyList(), listOf(diem("t", "truong", "", 3000, 40)))
        assertEquals(0, chay(DongCo(k), 0, 3500) { 90.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
    }

    @Test fun tenTruongCho_docChoDung() {
        fun cau(loai: String, ten: String) = CauNoi().luuY(SuKien.LuuYPhiaTruoc(DiemLuuY("x", loai, ten, 0.0, 0.0, 0), 500))
        assertEquals("Phía trước khoảng 500 mét có Trường Trung học cơ sở Tân Minh, anh đi chậm.", cau("truong", "Trưòng THCS Tân Minh"))
        assertEquals("Phía trước khoảng 500 mét có trường Trung học phổ thông Ngô Gia Tự, anh đi chậm.", cau("truong", "THPT Ngô Gia Tự"))
        assertEquals("Phía trước khoảng 500 mét có trường TH School Hòa Lạc, anh đi chậm.", cau("truong", "TH School Hòa Lạc"))
        assertEquals("Phía trước khoảng 500 mét có Mầm non Hoa Sen, anh đi chậm.", cau("truong", "MN Hoa Sen"))
        assertEquals("Phía trước khoảng 500 mét có chợ, đông người, anh đi chậm.", cau("cho", "Siêu thị Thử"))
        assertEquals("Phía trước khoảng 500 mét có Chợ Vân, đông người, anh đi chậm.", cau("cho", "Chợ Vân"))
    }

    @Test fun haiTruongSatNhau_chiNhacMotLan() {
        val k = khoLuuY(diem("a", "truong", "", 2000, 50), diem("b", "truong", "", 2150, -50))
        assertEquals(1, chay(DongCo(k), 0, 2600) { 40.0 }.count { it.second is SuKien.LuuYPhiaTruoc })
    }

    /** Dữ liệu thật Hà Nội: đếm trường, chợ; lái thử dọc các đoạn đường thật qua gần trường xem nhắc bao nhiêu lần mỗi km. */
    @Test fun duLieuThat_soTruongCho() {
        val tep = System.getenv("MUOI_DU_LIEU")?.let { File(it, "tram/ha-noi/tram.json") }
        Assume.assumeTrue("không có dữ liệu thật", tep != null && tep.length() > 0)
        val ds = DocLuuY.doc(tep!!.readText())
        println("Tốc độ: Hà Nội có ${ds.count { it.loai == "truong" }} trường, ${ds.count { it.loai == "cho" }} chợ trên bản đồ")
        Assume.assumeTrue("dữ liệu chưa có trường/chợ", ds.isNotEmpty())
        val td = File(System.getenv("MUOI_DU_LIEU"), "ha-noi/toc_do.json.gz").takeIf { it.exists() }?.let { DocDuLieu.tocDo(it.readBytes()) }
        Assume.assumeTrue("không có gói tốc độ", td != null)
        // Lái thử dọc 300 đường chính dài trên 1 km (đi xuôi), đếm số lần nhắc.
        val k = KhoDuLieu(emptyList(), td!!, emptyList(), emptyList(), emptyList(), ds)
        val thu = td.filter { it.loaiDuong in 1..4 && it.lat.size >= 3 }.filter { d ->
            var s = 0.0; for (i in 1 until d.lat.size) s += HinhHoc.khoangCach(d.lat[i - 1] / 1e5, d.lon[i - 1] / 1e5, d.lat[i] / 1e5, d.lon[i] / 1e5); s > 1000
        }.shuffled(java.util.Random(3)).take(300)
        var tongKm = 0.0; var soNhac = 0
        val viDu = ArrayList<String>()
        for (d in thu) {
            val nh = NhacLuuY(k)
            var t = 0L
            for (i in 1 until d.lat.size) {
                val aLa = d.lat[i - 1] / 1e5; val aLo = d.lon[i - 1] / 1e5; val bLa = d.lat[i] / 1e5; val bLo = d.lon[i] / 1e5
                val dai = HinhHoc.khoangCach(aLa, aLo, bLa, bLo); tongKm += dai / 1000
                val h = HinhHoc.huong(aLa, aLo, bLa, bLo)
                val n = maxOf(1, (dai / 11).toInt())
                for (j in 0 until n) {
                    val f = j.toDouble() / n
                    nh.xuLy(Diem(aLa + (bLa - aLa) * f, aLo + (bLo - aLo) * f, 40.0, h, t, 6.0, 0, 600), true)?.let {
                        soNhac++; if (viDu.size < 5) viDu += CauNoi().luuY(it)
                    }
                    t += 1000
                }
            }
        }
        println("Tốc độ: lái thử ${"%.0f".format(tongKm)} km đường thật: nhắc trường/chợ $soNhac lần (${"%.2f".format(soNhac / tongKm)} lần mỗi km)")
        viDu.forEach { println("Tốc độ: ví dụ: $it") }
    }
}
