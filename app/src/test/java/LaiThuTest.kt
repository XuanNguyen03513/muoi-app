package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/**
 * Lái thử trọn các tuyến thật (địa điểm công cộng) với dữ liệu thật của 4 tỉnh: GPS có sai số, xe tăng giảm tốc như thật,
 * câu nói xếp lượt đúng như trên xe. Đếm số câu, câu sai, camera bị sót.
 */
class LaiThuTest {
    private class Kq {
        var km = 0.0; val dem = java.util.TreeMap<String, Int>(); var noiMs = 0L; var tongMs = 0L; var chamNhat = 0L
        var bo = 0; var ngat = 0; var soXet = 0; var saiGioiHan = 0; var quaSai = 0; var khongChac = 0
        var camThat = 0; val sot = ArrayList<String>(); val camNham = ArrayList<String>(); val cau = ArrayList<String>(); val boChu = ArrayList<String>()
        var nangNhatMs = 0.0
    }

    private val thuMuc = System.getenv("MUOI_DAY_DU")?.let { File(it) }
    private val kho by lazy { TaiDuLieu(thuMuc!!).docTatCa() }

    /** Điểm cách đều 2 m trên tuyến: (lat, lon, hướng). */
    private fun rai(la: IntArray, lo: IntArray): List<DoubleArray> {
        val ra = ArrayList<DoubleArray>(); var du = 0.0
        for (i in 1 until la.size) {
            val a = la[i - 1] / 1e5; val b = lo[i - 1] / 1e5; val c = la[i] / 1e5; val d = lo[i] / 1e5
            val dai = HinhHoc.khoangCach(a, b, c, d); if (dai < 0.01) continue
            val h = HinhHoc.huong(a, b, c, d)
            var s = du
            while (s < dai) { ra.add(doubleArrayOf(a + (c - a) * s / dai, b + (d - b) * s / dai, h)); s += 2.0 }
            du = s - dai
        }
        return ra
    }

    /** Đoạn đường thật dưới bánh xe (không sai số); null nếu không rõ. */
    private fun doanThat(p: DoubleArray): DoanDuong? {
        var tot: DoanDuong? = null; var gan = 4.0
        for (d in kho.doanGan(p[0], p[1])) for (i in 1 until d.lat.size) {
            val (m, h) = HinhHoc.toiDoan(p[0], p[1], d.lat[i - 1] / 1e5, d.lon[i - 1] / 1e5, d.lat[i] / 1e5, d.lon[i] / 1e5)
            val l = HinhHoc.lech(p[2], h)
            if ((if (d.motChieu) l else minOf(l, 180 - l)) < 25 && m < gan) { gan = m; tot = d }
        }
        return tot
    }

    private fun lai(ten: String, nguongTang: Double, bot: Double, toiDa: Double, saiSo: Double, hat: Long, im: Boolean = false): Kq {
        val s = javaClass.getResource("/tuyen/$ten.txt")!!.readText().trim()
        val (la, lo) = DocDuLieu.giaiMaPolyline(s)
        val p = rai(la, lo)
        // Giới hạn thật mỗi 20 m; chỗ không rõ thì lấy theo chỗ trước.
        val n = p.size / 10 + 1
        val that = arrayOfNulls<DoanDuong>(n); val gh = IntArray(n)
        for (i in 0 until n) { that[i] = doanThat(p[minOf(i * 10, p.size - 1)]); gh[i] = that[i]?.gioiHan ?: (if (i > 0) gh[i - 1] else 50) }
        val r = java.util.Random(hat)
        val dc = DongCo(kho, nguongTang); val cn = CauNoi(java.util.Random(hat)); val hang = HangNoi(); val k = Kq()
        var viTri = 0.0; var v = 0.0; var t = 0L; var ex = 0.0; var ey = 0.0; var xongLuc = -1L; var dung = 0
        var toiDen = 500 + r.nextInt(600).toDouble()
        val baoGan = HashSet<String>(); val camGap = HashMap<String, Double>()
        val camTuyen = TimDuong.cameraTrenTuyen(Tuyen(0.0, 0.0, DoubleArray(la.size) { la[it] / 1e5 }, DoubleArray(lo.size) { lo[it] / 1e5 }, ""), kho)
        val lucNhan = HashMap<CauCho, Long>()
        fun doc(c: CauCho?) {
            if (c == null) { xongLuc = -1; return }
            val u = HangNoi.uocMs(c.chu); xongLuc = t + u; k.noiMs += u
            lucNhan[c]?.let { k.chamNhat = maxOf(k.chamNhat, t - it) }
            if (k.cau.size < 4000) k.cau.add("km ${"%.1f".format(viTri / 1000)} [${v.toInt()}] ${c.chu}")
        }
        val phoXa = toiDa < 60
        while (viTri < (p.size - 1) * 2.0) {
            val i = (viTri / 2).toInt(); val q = p[i]
            // Tốc độ muốn đi: thấp hơn giới hạn nhỏ nhất trong 120 m tới (tài xế nhìn biển mà giảm trước).
            val o = i / 10
            var muon = (o..minOf(n - 1, o + 6)).minOf { gh[it] } - bot
            muon = minOf(muon, toiDa)
            val rePhia = HinhHoc.lech(q[2], p[minOf(p.size - 1, i + 15)][2]); if (rePhia > 40) muon = minOf(muon, 20.0)
            if (phoXa && viTri > toiDen) { muon = 0.0; if (v < 1) { dung++; if (dung > 20) { dung = 0; toiDen = viTri + 400 + r.nextInt(700) } } }
            v = if (v < muon) minOf(muon, v + 4.0) else maxOf(muon, v - 9.0)
            // Sai số GPS trôi từ từ.
            ex = ex * 0.95 + r.nextGaussian() * saiSo * 0.31; ey = ey * 0.95 + r.nextGaussian() * saiSo * 0.31
            val d = Diem(q[0] + ey / 110_540, q[1] + ex / (111_320 * Math.cos(Math.toRadians(q[0]))), maxOf(0.0, v + r.nextGaussian() * 0.6),
                if (v > 5.4) (q[2] + r.nextGaussian() * 4 + 360) % 360 else null, t, saiSo, 1, 8 * 60)
            if (xongLuc in 0..t) doc(hang.xong(t))
            val t0 = System.nanoTime(); val ev = dc.xuLy(d); k.nangNhatMs = maxOf(k.nangNhatMs, (System.nanoTime() - t0) / 1e6)
            for (c in ev) {
                k.dem.merge(c.javaClass.simpleName + (if (c is SuKien.CameraPhiaTruoc) c.buoc.toString() else ""), 1, Int::plus)
                if (c is SuKien.CameraPhiaTruoc && c.buoc == 2) for (x in kho.cameras)
                    if (HinhHoc.khoangCach(x.lat, x.lon, c.camera.lat, c.camera.lon) <= 80) baoGan.add(x.id)
                if (c is SuKien.CameraPhiaTruoc && c.buoc <= 2 && camTuyen.none { HinhHoc.khoangCach(it.camera.lat, it.camera.lon, c.camera.lat, c.camera.lon) <= 80 })
                    k.camNham.add("b${c.buoc} km ${"%.1f".format(viTri / 1000)} còn ${c.khoangCachM} m ${c.camera.moTa}")
                if (c is SuKien.QuaTocDo && c.gioiHanKia != null) k.khongChac++
                else if (c is SuKien.QuaTocDo && bot >= 5) {
                    k.quaSai++
                    if (k.quaSai <= 6 && !im) println("Lái thử:   quá tốc độ SAI ở km ${"%.1f".format(viTri / 1000)}: xe ${v.toInt()}, Muối tưởng ${c.gioiHan}, thật ${gh[o]} (loại ${that[o]?.loaiDuong})")
                }
            }
            for (c in ev.map { cn.cho(it, t) }.sortedByDescending { it.uuTien }) { lucNhan[c] = t; hang.them(c, t)?.let { doc(it) } }
            if (v >= 10 && that[o] != null) { k.soXet++; if (dc.tinhHinh.gioiHan != gh[o]) k.saiGioiHan++ }
            for (c in camTuyen) { val m = HinhHoc.khoangCach(q[0], q[1], c.camera.lat, c.camera.lon); if (m < (camGap[c.camera.id] ?: 1e9)) camGap[c.camera.id] = m }
            viTri += v / 3.6; t += 1000
        }
        k.km = viTri / 1000; k.tongMs = t; k.bo = hang.bo.size; k.ngat = hang.soNgat; hang.bo.forEach { k.boChu.add(it.chu) }
        k.camThat = camTuyen.count { it.cachDauM > 300 }
        for (c in camTuyen) if (c.cachDauM > 300 && c.camera.id !in baoGan) k.sot.add("km ${"%.1f".format(c.cachDauM / 1000)} ${c.camera.moTa}")
        if (im) return k
        println("Lái thử: $ten giới hạn-$bot: ${"%.0f".format(k.km)} km, ${t / 60000} phút · " +
            "${k.cau.size} câu (${"%.1f".format(k.cau.size * 10 / k.km)} câu/10 km, nói ${k.noiMs * 100 / t}% thời gian) · bỏ ${k.bo} · ngắt ${k.ngat} · chậm nhất ${k.chamNhat / 1000.0} s")
        println("Lái thử:   ${k.dem} · giới hạn sai ${"%.1f".format(k.saiGioiHan * 100.0 / maxOf(1, k.soXet))}% · quá tốc độ sai ${k.quaSai}, nói không chắc ${k.khongChac} · camera ${k.camThat}, sót ${k.sot.size}, nhầm ${k.camNham.size} · tính nặng nhất ${"%.0f".format(k.nangNhatMs)} ms")
        if (k.sot.isNotEmpty()) println("Lái thử:   SÓT: " + k.sot.take(8).joinToString(" | "))
        if (k.camNham.isNotEmpty()) println("Lái thử:   NHẦM: " + k.camNham.take(8).joinToString(" | "))
        k.cau.filter { it.contains("cấm ô tô") }.take(5).forEach { println("Lái thử:   CẤM Ô TÔ: $it") }
        k.cau.filter { it.contains("chưa biết đúng chỗ") || it.contains("bên dưới có") }.take(12).forEach { println("Lái thử:   TUYẾN: $it") }
        if (k.boChu.isNotEmpty()) println("Lái thử:   BỎ: " + k.boChu.take(6).joinToString(" | "))
        return k
    }

    private val tuyen = listOf(Triple("pho", 45.0, 8.0), Triple("vanh_dai_3", 100.0, 6.0), Triple("cao_toc_ninh_binh", 120.0, 6.0),
        Triple("tuyen_quang", 100.0, 6.0), Triple("phu_tho", 90.0, 6.0), Triple("lang_ninh_binh", 70.0, 6.0))
        .flatMap { listOf(it, it.copy(first = it.first + "_ve")) } + Triple("duoi_vanh_dai_3", 60.0, 8.0)

    @Test fun laiTronTuyen() {
        Assume.assumeTrue("không có dữ liệu thật", thuMuc != null && File(thuMuc, "ha-noi/camera.json").exists())
        var camThat = 0; var sot = 0; var quaSai = 0; var xet = 0; var sai = 0; var km = 0.0; val loi = ArrayList<String>()
        for ((ten, toiDa, saiSo) in tuyen) {
            val k = lai(ten, 120.0, 7.0, toiDa, saiSo, 11)
            camThat += k.camThat; sot += k.sot.size; quaSai += k.quaSai; xet += k.soXet; sai += k.saiGioiHan; km += k.km
            k.cau.take(if (ten == "pho" || ten == "duoi_vanh_dai_3") 45 else 5).forEach { println("Lái thử:     $it") }
            if (k.noiMs * 100 / k.tongMs > 15) loi += "$ten: nói quá nhiều"
            if (k.cau.any { it.contains("cấm ô tô") && !it.contains("cấm đến") }) loi += "$ten: báo nhầm đường cấm ô tô"
        }
        println("Lái thử: TỔNG ${"%.0f".format(km)} km, camera $camThat, sót $sot · quá tốc độ sai $quaSai · giới hạn sai ${"%.2f".format(sai * 100.0 / xet)}% · lỗi $loi")
        assertEquals("sót camera", 0, sot)
        assertEquals(emptyList<String>(), loi)
        assertTrue("báo quá tốc độ sai $quaSai lần", quaSai <= km / 50)
    }

    /** Vành đai 3: đường trên cao và đường bên dưới trùng nhau trên bản đồ. Thử nhiều ngưỡng, nhiều mức sai số GPS. */
    @Test fun haiTangDuong() {
        Assume.assumeTrue("không có dữ liệu thật", thuMuc != null && File(thuMuc, "ha-noi/camera.json").exists())
        for (nguong in listOf(120.0, 240.0)) for (saiSo in listOf(4.0, 8.0)) {
            val dong = StringBuilder()
            for (ten in listOf("vanh_dai_3", "vanh_dai_3_ve", "duoi_vanh_dai_3")) {
                val ds = (1L..4L).map { lai(ten, nguong, 7.0, if (ten.startsWith("duoi")) 60.0 else 100.0, saiSo, it, im = true) }
                dong.append(" $ten: giới hạn sai ${"%.1f".format(ds.sumOf { it.saiGioiHan } * 100.0 / ds.sumOf { it.soXet })}%, hô sai ${ds.sumOf { it.quaSai }}, không chắc ${ds.sumOf { it.khongChac }};")
            }
            println("Lái thử: ngưỡng $nguong sai số $saiSo m ·$dong")
        }
    }

    @Test fun laiSatGioiHan_khongNhacDonDap() {
        Assume.assumeTrue("không có dữ liệu thật", thuMuc != null && File(thuMuc, "ha-noi/camera.json").exists())
        for ((ten, _, saiSo) in tuyen.filter { !it.first.endsWith("_ve") }) lai(ten, 120.0, 3.0, 120.0, saiSo, 5)
    }

    /** Đường trên cao (100) và đường dưới (60) cách nhau 6 m: chạy 75 thì nói "có thể", không quả quyết; chạy 110 thì quả quyết. */
    @Test fun haiDuongSatNhau_noiKhongChac() {
        fun duong(loai: Int, gh: Int, lechM: Double) = DoanDuong(loai, gh, 1, gh, IntArray(41) { ((la0 + it * 100 / mDo) * 1e5).toInt() }, IntArray(41) { Math.round((lo0 + lechM / 103_900) * 1e5).toInt() })
        val k = KhoDuLieu(emptyList(), listOf(duong(1, 60, 0.0), duong(0, 100, 6.0)))
        fun di(v: Double, lech: Double): List<SuKien.QuaTocDo> {
            val dc = DongCo(k); val ra = ArrayList<SuKien.QuaTocDo>(); var m = 0.0; var t = 0L
            while (m < 3000) { ra += dc.xuLy(Diem(la0 + m / mDo, lo0 + lech / 103_900, v, 0.0, t, 5.0)).filterIsInstance<SuKien.QuaTocDo>(); m += v / 3.6; t += 1000 }
            return ra
        }
        for (lech in listOf(1.0, 5.0)) {
            val a = di(75.0, lech); assertEquals("lệch $lech", 1, a.size); assertTrue(a[0].gioiHanKia != null && a[0].gioiHan == 60)
        }
        assertTrue(di(110.0, 5.0).any { it.gioiHanKia == null })
        assertTrue(CauNoi().tocDo(di(75.0, 1.0)[0]).contains("có thể"))
    }

    @Test fun lanBanDoGhiNguoc_boQua() {
        assertTrue(MoTaNgaTu.lanVoLy(listOf("through", "through", "left")))
        assertTrue(MoTaNgaTu.lanVoLy(listOf("right", "through")))
        assertTrue(!MoTaNgaTu.lanVoLy(listOf("left", "through", "right")))
        assertTrue(!MoTaNgaTu.lanVoLy(listOf("left", "left")))
    }

    /** Làn xe máy (cấm ô tô) vẽ cách đường lớn 2 m, như cầu Thăng Long: không được báo. Vào hẳn phố cấm riêng thì báo. */
    @Test fun duongCamOToSatDuongLon_khongBao() {
        fun cam(lechM: Double) = DoanCam("x", "cam_o_to", null, 0, "Cầu Thử", doubleArrayOf(la0, la0 + 2000 / mDo), doubleArrayOf(lo0 + lechM / 103_900, lo0 + lechM / 103_900))
        fun duong(loai: Int, lechM: Double) = DoanDuong(loai, 60, 1, 60, IntArray(21) { ((la0 + it * 100 / mDo) * 1e5).toInt() }, IntArray(21) { Math.round((lo0 + lechM / 103_900) * 1e5).toInt() })
        fun dem(k: KhoDuLieu, lech: Double = 0.0) = chay(DongCo(k), 100, 1500, lechDong = lech).count { it is SuKien.VaoDoanCam }
        assertEquals(0, dem(KhoDuLieu(emptyList(), listOf(duong(1, 0.0)), doanCam = listOf(cam(2.0)))))
        assertEquals(0, dem(KhoDuLieu(emptyList(), listOf(duong(6, 0.0)), doanCam = listOf(cam(8.0)))))
        assertEquals(1, dem(KhoDuLieu(emptyList(), listOf(duong(6, 0.0)), doanCam = listOf(cam(0.0)))))
    }

    // ---- Xếp lượt nói ----
    @Test fun hangNoi_cauGapNgat_cauCuQuaHanThiBo() {
        val h = HangNoi()
        val a = CauCho("a", 1, 100_000); val b = CauCho("b", 2, 5_000); val c = CauCho("c", 3, 9_000); val d = CauCho("d", 1, 3_000)
        assertEquals(a, h.them(a, 0)); assertEquals(null, h.them(b, 100)); assertEquals(null, h.them(d, 100))
        assertEquals(c, h.them(c, 200)); assertEquals(b, h.xong(2_000)); assertEquals(null, h.xong(4_000))
        assertEquals(listOf(d), h.bo)
    }

    @Test fun hangNoi_boDocTreo_vanNoiTiep() {
        val h = HangNoi(); h.them(CauCho("một", 2, 1_000), 0)
        val x = CauCho("hai", 1, 100_000)
        assertEquals(x, h.them(x, 30_000))
    }

    @Test fun matGps_baoMotLan_coLaiThiBao() {
        val g = CanhGps()
        assertEquals(null, g.kiemTra(50_000, 0, null)); assertTrue(g.kiemTra(62_000, 0, null)!!.contains("chưa bắt được"))
        assertEquals(null, g.kiemTra(64_000, 0, null)); assertTrue(g.kiemTra(70_000, 0, 69_500)!!.contains("Có GPS"))
        assertEquals(null, g.kiemTra(80_000, 0, 69_500)); assertEquals(null, g.kiemTra(90_000, 0, 69_500))   // hầm ngắn, vừa báo xong: không nói
        assertEquals(null, g.kiemTra(92_000, 0, 91_800))
        assertTrue(g.kiemTra(400_000, 0, 380_000)!!.contains("Mất tín hiệu"))
    }

    // ---- Camera ----
    private val la0 = 21.0; private val lo0 = 105.8; private val mDo = 110_540.0
    private fun chay(dc: DongCo, tu: Int, den: Int, t0: Long = 0, lechDong: Double = 0.0): List<SuKien> {
        val ra = ArrayList<SuKien>(); var m = tu.toDouble(); var t = t0; val c = if (den > tu) 1 else -1
        while ((den - m) * c > 0) { ra += dc.xuLy(Diem(la0 + m / mDo, lo0 + lechDong / 103_900, 40.0, if (c > 0) 0.0 else 180.0, t, 5.0)); m += 11.1 * c; t += 1000 }
        return ra
    }
    private fun cam(id: String, m: Int, loai: String = "giam_sat") = Camera(id, la0 + m / mDo, lo0, loai, "cao", "")

    @Test fun camera_quayDauVeNgay_vanBaoLai() {
        val dc = DongCo(KhoDuLieu(listOf(cam("a", 1500)), emptyList()))
        chay(dc, 900, 2100)
        assertTrue(chay(dc, 2100, 1300, 200_000).any { it is SuKien.CameraPhiaTruoc && it.buoc == 2 })
    }

    @Test fun camera_cungNgaTu_noiMotLan_cameraTiepTheoVanBao() {
        val dc = DongCo(KhoDuLieu(listOf(cam("a", 1500), cam("b", 1530), cam("c", 1750)), emptyList()))
        val ev = chay(dc, 900, 1900).filterIsInstance<SuKien.CameraPhiaTruoc>()
        assertEquals("gần: một cho ngã tư, một cho camera sau", 2, ev.count { it.buoc == 2 })
    }

    @Test fun viTriMangSaiNhieu_khongLamMatCanhBao() {
        val dc = DongCo(KhoDuLieu(listOf(cam("a", 1500)), emptyList()))
        chay(dc, 700, 900)
        dc.xuLy(Diem(la0 + 1500 / mDo, lo0, null, null, 19_000, 800.0))       // vị trí mạng nhảy sát camera
        assertTrue(chay(dc, 900, 1450, 20_000).any { it is SuKien.CameraPhiaTruoc && it.buoc == 2 })
    }

    @Test fun vungChuaCoCamera_noiThat() {
        val dc = DongCo(KhoDuLieu(listOf(Camera("x", la0 + 1.0, lo0, "giam_sat", "cao", "")), emptyList()))
        assertEquals(1, chay(dc, 0, 5000).count { it is SuKien.VungThieu })
    }

    /** GPS kém kéo dài: không được giữ giới hạn của con đường đã rời. */
    @Test fun gpsKemKeoDai_boGioiHanCu() {
        val d40 = DoanDuong(2, 40, 0, 40, IntArray(11) { ((la0 + it * 100 / mDo) * 1e5).toInt() }, IntArray(11) { (lo0 * 1e5).toInt() })
        val dc = DongCo(KhoDuLieu(emptyList(), listOf(d40)))
        var m = 0.0; var t = 0L; var nhacSai = 0
        while (m < 4000) {
            val sk = dc.xuLy(Diem(la0 + m / mDo, lo0, 60.0, 0.0, t, if (m < 900) 5.0 else 45.0))
            if (m > 1300) nhacSai += sk.count { it is SuKien.QuaTocDo }
            if (m in 500.0..800.0) org.junit.Assert.assertEquals(40, dc.tinhHinh.gioiHan)
            m += 60 / 3.6; t += 1000
        }
        org.junit.Assert.assertEquals(null, dc.tinhHinh.gioiHan)
        org.junit.Assert.assertEquals(0, nhacSai)
    }

    @Test fun hangNoi_biTreo_chiKhiDocQuaLau() {
        val h = HangNoi()
        assertTrue(!h.biTreo(1_000_000))
        h.them(CauCho("Đã qua camera.", 1, 60_000), 0)
        assertTrue(!h.biTreo(3_000)); assertTrue(h.biTreo(20_000))
        h.xong(21_000); assertTrue(!h.biTreo(60_000))
    }
}
