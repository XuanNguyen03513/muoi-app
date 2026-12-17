package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Thử bộ tính cảnh báo trên máy chủ GitHub trước khi dựng app. */
class DongCoTest {
    private val lat0 = 21.0
    private val lon0 = 105.8
    private val mDo = 110_540.0

    /** Một con đường thẳng hướng Bắc, giới hạn 40 km/h, dài 3 km. */
    private fun duongThang(gioiHan: Int = 40, co: Int = 0): DoanDuong {
        val la = IntArray(31) { ((lat0 + it * 100 / mDo) * 1e5).toInt() }
        val lo = IntArray(31) { (lon0 * 1e5).toInt() }
        return DoanDuong(2, gioiHan, co, 50, la, lo)
    }

    private fun chay(dc: DongCo, tuM: Int, denM: Int, kmh: Double, huong: Double): List<Pair<Int, SuKien>> {
        val ra = ArrayList<Pair<Int, SuKien>>()
        val buoc = kmh / 3.6
        var m = tuM.toDouble(); var t = 0L
        val chieu = if (denM >= tuM) 1 else -1
        while ((denM - m) * chieu > 0) {
            for (s in dc.xuLy(Diem(lat0 + m / mDo, lon0, kmh, huong, t, 5.0))) ra.add(m.toInt() to s)
            m += buoc * chieu; t += 1000
        }
        return ra
    }

    @Test fun giaiMaPolyline_dungMauCuaGoogle() {
        val (la, lo) = DocDuLieu.giaiMaPolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(listOf(3850000, 4070000, 4325200), la.toList())
        assertEquals(listOf(-12020000, -12095000, -12645300), lo.toList())
    }

    @Test fun camera_baoDuBaLan_xaGanDaQua() {
        val cam = Camera("c1", lat0 + 1500 / mDo, lon0, "giam_sat", "cao", "Thử")
        val ev = chay(DongCo(KhoDuLieu(listOf(cam), listOf(duongThang()))), 0, 2000, 38.0, 0.0)
        val cams = ev.filter { it.second is SuKien.CameraPhiaTruoc }.map { it.first to (it.second as SuKien.CameraPhiaTruoc).buoc }
        println("Camera: $cams")
        assertEquals(listOf(1, 2, 3), cams.map { it.second })
        assertTrue("báo xa trong khoảng 1000..1260 m đường đi", cams[0].first in 1000..1260)
        assertTrue("báo gần trong khoảng 1300..1310", cams[1].first in 1295..1315)
        assertTrue("báo đã qua sau camera", cams[2].first in 1500..1600)
    }

    @Test fun camera_tren90kmh_baoTu800m() {
        val cam = Camera("c1", lat0 + 2500 / mDo, lon0, "toc_do", "cao", "")
        val ev = chay(DongCo(KhoDuLieu(listOf(cam), emptyList())), 0, 2600, 100.0, 0.0)
        val dau = ev.first { it.second is SuKien.CameraPhiaTruoc }
        assertTrue("báo đầu tiên ở khoảng 800 m trước camera, thực tế ${2500 - dau.first}", 2500 - dau.first in 770..800)
    }

    @Test fun camera_saulung_khongBao() {
        val cam = Camera("c1", lat0 - 300 / mDo, lon0, "den_do", "cao", "")
        val ev = chay(DongCo(KhoDuLieu(listOf(cam), emptyList())), 0, 2000, 40.0, 0.0)
        assertTrue(ev.none { it.second is SuKien.CameraPhiaTruoc })
    }

    @Test fun camera_duongSongSongCach300m_khongBao() {
        val cam = Camera("c1", lat0 + 1500 / mDo, lon0 + 300 / (111_320.0 * Math.cos(Math.toRadians(lat0))), "giam_sat", "cao", "")
        val ev = chay(DongCo(KhoDuLieu(listOf(cam), emptyList())), 0, 2500, 40.0, 0.0)
        assertTrue(ev.none { it.second is SuKien.CameraPhiaTruoc })
    }

    @Test fun camera_quayLai_duocBaoLaiLanSau() {
        val cam = Camera("c1", lat0 + 1500 / mDo, lon0, "giam_sat", "cao", "")
        val dc = DongCo(KhoDuLieu(listOf(cam), emptyList()))
        val di = chay(dc, 0, 1700, 40.0, 0.0).count { it.second is SuKien.CameraPhiaTruoc }
        // Đi tiếp xa hơn 1,5 km rồi quay đầu về.
        chay(dc, 1700, 3100, 40.0, 0.0)
        val ve = chay(dc, 3100, 1000, 40.0, 180.0).count { it.second is SuKien.CameraPhiaTruoc }
        assertEquals(3, di); assertEquals(3, ve)
    }

    @Test fun tocDo_vuot_3giay_moiNhac_va30giayNhacLai() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duongThang(40))))
        val ev = chay(dc, 0, 2800, 55.0, 0.0).filter { it.second is SuKien.QuaTocDo }
        println("Tốc độ: ${ev.map { it.first }}")
        assertTrue(ev.isNotEmpty())
        assertEquals(40, (ev[0].second as SuKien.QuaTocDo).gioiHan)
        // 55 km/h trên đường 40: nhắc lần đầu sau khoảng 2 giây (~30 m), sau đó cách nhau ít nhất 30 giây (~450 m).
        assertTrue("nhắc lần đầu sau 2 giây", ev[0].first in 20..80)
        assertTrue("không nhắc dồn dập", ev.zipWithNext().all { (a, b) -> b.first - a.first >= 450 })
        val dc2 = DongCo(KhoDuLieu(emptyList(), listOf(duongThang(40))))
        assertTrue("đi đúng tốc độ thì không nhắc", chay(dc2, 0, 2000, 39.0, 0.0).none { it.second is SuKien.QuaTocDo })
    }

    @Test fun tocDo_duongMotChieu_diNguocKhongNhanDoan() {
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(duongThang(40, co = 1))))
        chay(dc, 2000, 500, 30.0, 180.0)
        assertEquals(null, dc.tinhHinh.gioiHan)
        val dc2 = DongCo(KhoDuLieu(emptyList(), listOf(duongThang(40, co = 1))))
        chay(dc2, 500, 2000, 30.0, 0.0)
        assertEquals(40, dc2.tinhHinh.gioiHan)
    }

    @Test fun cauNoi_moiCheDoDeuCoCau_vaKhongDocChuKu() {
        val cam = Camera("c", 0.0, 0.0, "den_do", "thap", "")
        for (cd in CheDo.values()) for (khach in listOf(false, true)) {
            val cn = CauNoi(java.util.Random(1)).apply { cheDo = cd; coKhach = khach }
            val cau = listOf(cn.chao(), cn.ketThuc(),
                cn.camera(SuKien.CameraPhiaTruoc(cam, 480, 1)), cn.camera(SuKien.CameraPhiaTruoc(cam, 190, 2)),
                cn.camera(SuKien.CameraPhiaTruoc(cam, 50, 3)), cn.tocDo(SuKien.QuaTocDo(50, 62, true, false)),
                cn.tocDo(SuKien.QuaTocDo(50, 80, false, true)))
            for (c in cau) {
                assertTrue(c.isNotBlank()); assertTrue("không viết 'ku' cho máy đọc: $c", !c.contains(" ku "))
                if (khach) assertTrue("có khách thì không gọi biệt danh: $c", !c.contains("Hải"))
            }
            println("$cd khach=$khach: ${cau.joinToString(" | ")}")
        }
    }

    /** Thử với dữ liệu thật Hà Nội (máy chủ tải về trước khi chạy). */
    @Test fun duLieuThat_HaNoi() {
        val thuMuc = System.getenv("MUOI_DU_LIEU")?.let { File(it) } ?: return
        if (!File(thuMuc, "ha-noi/camera.json").exists()) return
        val t0 = System.currentTimeMillis()
        val kho = TaiDuLieu(thuMuc).docTatCa()
        println("Nạp ${kho.cameras.size} camera, ${kho.doan.size} đoạn trong ${System.currentTimeMillis() - t0} ms")
        assertTrue(kho.cameras.size > 100); assertTrue(kho.doan.size > 50_000)

        // Đặt xe giữa các đoạn đường chính, đi đúng hướng đoạn: phải nhận ra giới hạn của chính đoạn đó.
        val mau = kho.doan.filter { it.loaiDuong <= 3 && !it.laNhanh && it.lat.size >= 2 }.take(300)
        var dung = 0
        for (d in mau) {
            val la = (d.lat[0] + d.lat[1]) / 2e5; val lo = (d.lon[0] + d.lon[1]) / 2e5
            val h = HinhHoc.huong(d.lat[0] / 1e5, d.lon[0] / 1e5, d.lat[1] / 1e5, d.lon[1] / 1e5)
            val dc = DongCo(kho)
            dc.xuLy(Diem(la, lo, 40.0, h, 0, 5.0)); dc.xuLy(Diem(la, lo, 40.0, h, 1000, 5.0))
            if (dc.tinhHinh.gioiHan == d.gioiHan) dung++
        }
        println("Khớp giới hạn: $dung/${mau.size}")
        assertTrue("khớp ít nhất 85%", dung * 100 >= mau.size * 85)

        // Đi thẳng vào mỗi camera từ phía Nam 700 m: camera nào cũng phải được báo gần.
        var duocBao = 0; val soThu = minOf(100, kho.cameras.size)
        for (c in kho.cameras.take(soThu)) {
            val dc = DongCo(KhoDuLieu(listOf(c), emptyList()))
            var m = -700.0; var t = 0L; var co = false
            while (m < 100) {
                for (s in dc.xuLy(Diem(c.lat + m / mDo, c.lon, 40.0, 0.0, t, 5.0)))
                    if (s is SuKien.CameraPhiaTruoc && s.buoc == 2) co = true
                m += 11.0; t += 1000
            }
            if (co) duocBao++
        }
        assertEquals(soThu, duocBao)
    }
}
