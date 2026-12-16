package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Thử cảnh báo trước ngã tư: cấm rẽ, cấm quay đầu, làn chỉ để rẽ. */
class NgaTuTest {
    private val lat0 = 21.0
    private val lon0 = 105.8
    private val mDo = 110_540.0
    private val mKinh = 111_320.0 * Math.cos(Math.toRadians(lat0))

    /** Ngã tư ở 450 m về phía Bắc; đoạn dẫn vào là đường thẳng đi lên phía Bắc. */
    private fun ngaTu(cam: List<LuatCam>, lan: List<String>? = null, lechDongM: Double = 0.0): DiemCam {
        val la = DoubleArray(10) { lat0 + it * 50 / mDo }
        val lo = DoubleArray(10) { lon0 + lechDongM / mKinh }
        return DiemCam("t1", la.last(), lo.last(), la, lo, "Phố Thử", cam, lan)
    }

    private fun chay(
        dc: DongCo, tuM: Int, denM: Int, kmh: Double, huong: Double, thu: Int? = 0, phut: Int? = 600,
    ): List<Pair<Int, SuKien>> {
        val ra = ArrayList<Pair<Int, SuKien>>()
        val buoc = kmh / 3.6
        var m = tuM.toDouble(); var t = 0L
        val chieu = if (denM >= tuM) 1 else -1
        while ((denM - m) * chieu > 0) {
            for (s in dc.xuLy(Diem(lat0 + m / mDo, lon0, kmh, huong, t, 5.0, thu, phut))) ra.add(m.toInt() to s)
            m += buoc * chieu; t += 1000
        }
        return ra
    }

    private fun suKienNgaTu(ds: List<Pair<Int, SuKien>>) = ds.filter { it.second is SuKien.NgaTuPhiaTruoc }

    @Test fun camReTrai_nhacMotLan_khiConKhoang300m() {
        val kho = KhoDuLieu(emptyList(), emptyList(), listOf(ngaTu(listOf(LuatCam("no_left_turn", null, "Phố Bên")))))
        val ev = suKienNgaTu(chay(DongCo(kho), 0, 600, 40.0, 0.0))
        assertEquals(1, ev.size)
        val s = ev[0].second as SuKien.NgaTuPhiaTruoc
        assertTrue("nhắc lúc còn ${s.khoangCachM} m", s.khoangCachM in 280..300)
        val cau = CauNoi().ngaTu(s)
        println("Ngã tư: $cau")
        assertTrue(cau.contains("cấm rẽ trái vào Phố Bên"))
        assertTrue(cau.startsWith("Phía trước 300 mét"))
    }

    @Test fun diNguocChieu_hoacDuongSongSong_khongNhac() {
        val kho = KhoDuLieu(emptyList(), emptyList(), listOf(ngaTu(listOf(LuatCam("no_u_turn", null, "")))))
        assertEquals(0, suKienNgaTu(chay(DongCo(kho), 600, 0, 40.0, 180.0)).size)
        val khoSongSong = KhoDuLieu(emptyList(), emptyList(),
            listOf(ngaTu(listOf(LuatCam("no_u_turn", null, ""))), lechDongM = 200.0)))
        assertEquals(0, suKienNgaTu(chay(DongCo(khoSongSong), 0, 600, 40.0, 0.0)).size)
    }

    @Test fun camTheoGio_chiNhacTrongGioCam() {
        // Cấm rẽ trái thứ Hai đến thứ Sáu, 6:00–9:00.
        val luat = LuatCam("no_left_turn", listOf(intArrayOf(0b0011111, 360, 540)), "")
        val kho = KhoDuLieu(emptyList(), emptyList(), listOf(ngaTu(listOf(luat))))
        val trongGio = suKienNgaTu(chay(DongCo(kho), 0, 600, 40.0, 0.0, thu = 0, phut = 480))
        assertEquals(1, trongGio.size)
        val s = trongGio[0].second as SuKien.NgaTuPhiaTruoc
        assertEquals(540, s.denPhut)
        assertTrue(CauNoi().ngaTu(s).contains("cấm đến 9 giờ"))
        assertEquals(0, suKienNgaTu(chay(DongCo(kho), 0, 600, 40.0, 0.0, thu = 0, phut = 600)).size)
        assertEquals(0, suKienNgaTu(chay(DongCo(kho), 0, 600, 40.0, 0.0, thu = 6, phut = 480)).size)   // Chủ nhật
    }

    @Test fun nhanh_tren60kmh_nhacTu400m() {
        val kho = KhoDuLieu(emptyList(), emptyList(), listOf(ngaTu(listOf(LuatCam("no_right_turn", null, "")))))
        val ev = suKienNgaTu(chay(DongCo(kho), 0, 600, 70.0, 0.0))
        assertEquals(1, ev.size)
        assertTrue((ev[0].second as SuKien.NgaTuPhiaTruoc).khoangCachM in 360..400)
    }

    @Test fun lan_moTaLanChiRe() {
        assertEquals(listOf("làn trái cùng chỉ rẽ trái") to 1, MoTaNgaTu.lanChiRe(listOf("left", "through", "through;right")))
        assertEquals(listOf("hai làn bên trái chỉ rẽ trái") to 2, MoTaNgaTu.lanChiRe(listOf("left", "left", "through")))
        assertEquals(listOf("làn trái chỉ rẽ trái hoặc quay đầu") to 1, MoTaNgaTu.lanChiRe(listOf("reverse;left", "through")))
        assertEquals(listOf("làn phải cùng chỉ rẽ phải") to 1, MoTaNgaTu.lanChiRe(listOf("through", "through", "right")))

        val kho = KhoDuLieu(emptyList(), emptyList(), listOf(ngaTu(emptyList(), listOf("left", "through", "through"))))
        val ev = suKienNgaTu(chay(DongCo(kho), 0, 600, 40.0, 0.0))
        assertEquals(1, ev.size)
        val cau = CauNoi().ngaTu(ev[0].second as SuKien.NgaTuPhiaTruoc)
        println("Ngã tư: $cau")
        assertEquals("Phía trước 300 mét, làn trái cùng chỉ rẽ trái, đi thẳng thì anh tránh làn đó.", cau)
    }

    @Test fun docBienCam_json() {
        val json = """{"diem":[{"id":"5-7","lat":21.004,"lon":105.8,"dai":450,"duong":"_qd_C_awdSmX?",
            "ten":"Phố Thử","cam":[{"loai":"no_u_turn","gio":[[31,360,540]],"vao":"","nguon":"osm r1"},
            {"loai":"la_gi_do","gio":null,"vao":"","nguon":"osm r2"}],"lan":["left","through"]}]}"""
        val ds = DocBienCam.doc(json)
        assertEquals(1, ds.size)
        assertEquals(1, ds[0].cam.size)
        assertEquals(540, ds[0].cam[0].gio!![0][2])
        assertEquals(listOf("left", "through"), ds[0].lan)
        assertEquals(2, ds[0].laDuong.size)
    }

    /** Dữ liệu thật Hà Nội: chạy dọc 200 đoạn dẫn vào, Muối phải nhắc ở hầu hết các ngã tư. */
    @Test fun duLieuThat_HaNoi() {
        val tep = System.getenv("MUOI_DU_LIEU")?.let { File(it, "ha-noi/bien_cam.json") }
        Assume.assumeTrue(tep != null && tep.exists())
        val ds = DocBienCam.doc(tep!!.readText())
        val coCam = ds.count { it.cam.isNotEmpty() }; val coLan = ds.count { it.lan != null }
        println("Ngã tư: nạp ${ds.size} điểm (có biển cấm $coCam, có mũi tên làn $coLan)")
        assertTrue(ds.size > 300)
        val kho = KhoDuLieu(emptyList(), emptyList(), ds)
        val thu = ds.filter { it.cam.any { c -> c.gio == null } && it.tong >= 300 }.shuffled(java.util.Random(7)).take(200)
        var duoc = 0
        val viDu = ArrayList<String>()
        for (c in thu) {
            val dc = DongCo(kho)
            var t = 0L; var nhac = false
            // Đi dọc đoạn dẫn vào, mỗi giây 11 m (40 km/h).
            var m = 0.0
            while (m < c.tong - 10) {
                var i = 1
                while (i < c.congDon.size - 1 && c.congDon[i] < m) i++
                val f = ((m - c.congDon[i - 1]) / (c.congDon[i] - c.congDon[i - 1])).coerceIn(0.0, 1.0)
                val la = c.laDuong[i - 1] + (c.laDuong[i] - c.laDuong[i - 1]) * f
                val lo = c.loDuong[i - 1] + (c.loDuong[i] - c.loDuong[i - 1]) * f
                val h = HinhHoc.huong(c.laDuong[i - 1], c.loDuong[i - 1], c.laDuong[i], c.loDuong[i])
                for (s in dc.xuLy(Diem(la, lo, 40.0, h, t, 5.0, 2, 720))) {
                    if (s is SuKien.NgaTuPhiaTruoc && s.diem.id == c.id) {
                        nhac = true
                        if (viDu.size < 5) viDu.add(CauNoi().ngaTu(s) + " (${c.ten})")
                    }
                }
                m += 11; t += 1000
            }
            if (nhac) duoc++
        }
        for (v in viDu) println("Ngã tư: ví dụ: $v")
        println("Ngã tư: nhắc được $duoc/${thu.size}")
        assertTrue(duoc >= thu.size * 0.9)
    }
}
