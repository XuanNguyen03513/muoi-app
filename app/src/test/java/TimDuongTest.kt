package vn.muoi.troly

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import java.io.File

/** Thử phần tìm địa chỉ và tính tuyến (đọc kết quả, camera trên tuyến). */
class TimDuongTest {
    private val mDo = 110_540.0

    /** Mã hóa polyline (ngược với giải mã), để tạo dữ liệu thử. */
    private fun maHoa(la: List<Double>, lo: List<Double>): String {
        val sb = StringBuilder()
        var pLa = 0; var pLo = 0
        fun so(v: Int) {
            var x = if (v < 0) (v shl 1).inv() else v shl 1
            while (x >= 0x20) { sb.append(((0x20 or (x and 0x1f)) + 63).toChar()); x = x shr 5 }
            sb.append((x + 63).toChar())
        }
        for (i in la.indices) {
            val a = Math.round(la[i] * 1e5).toInt(); val b = Math.round(lo[i] * 1e5).toInt()
            so(a - pLa); so(b - pLo); pLa = a; pLo = b
        }
        return sb.toString()
    }

    /** Tuyến thẳng hướng Bắc dài 3 km tại kinh độ 105.8. */
    private fun tuyenThang(): Tuyen {
        val la = List(31) { 21.0 + it * 100 / mDo }
        val lo = List(31) { 105.8 }
        val json = """{"code":"Ok","routes":[{"distance":3000,"duration":300,
            "geometry":"${maHoa(la, lo)}",
            "legs":[{"steps":[{"name":"Đường Thử","distance":2500},{"name":"","ref":"QL1","distance":500}]}]}]}"""
        return TimDuong.docTuyen(json)[0]
    }

    @Test fun docTuyen_dungQuangDuongVaToaDo() {
        val t = tuyenThang()
        assertEquals(3000.0, t.quangDuongM, 0.1)
        assertEquals(31, t.lat.size)
        assertEquals(21.0, t.lat[0], 1e-5)
        assertEquals("Đường Thử → QL1", t.qua)
        assertEquals(3000.0, TimDuong.chieuDai(t), 15.0)
    }

    @Test fun docTuyen_loiMayChu_baoLoi() {
        try {
            TimDuong.docTuyen("""{"code":"NoRoute","message":"Impossible route"}""")
            throw AssertionError("phải báo lỗi")
        } catch (e: IllegalStateException) { }
    }

    @Test fun docDiaDiem_photon() {
        val json = """{"type":"FeatureCollection","features":[
            {"type":"Feature","properties":{"name":"Bệnh viện Bạch Mai","housenumber":"78","street":"Đường Giải Phóng",
              "district":"Kim Liên","city":"Hà Nội"},"geometry":{"type":"Point","coordinates":[105.8396722,21.0018168]}},
            {"type":"Feature","properties":{"housenumber":"12","street":"Phố Huế","city":"Hà Nội"},
              "geometry":{"type":"Point","coordinates":[105.85,21.01]}},
            {"type":"Feature","properties":{"city":"Hà Nội"},"geometry":{"type":"Point","coordinates":[105.85,21.01]}}]}"""
        val ds = TimDuong.docDiaDiem(json)
        assertEquals(2, ds.size)
        assertEquals("Bệnh viện Bạch Mai", ds[0].ten)
        assertEquals("78 Đường Giải Phóng, Kim Liên, Hà Nội", ds[0].diaChi)
        assertEquals(21.0018168, ds[0].lat, 1e-7)
        assertEquals("12 Phố Huế", ds[1].ten)
    }

    @Test fun diaChiDayDu_boSoNhaVaTo_thuBotDan() {
        val (cach, so) = TimDuong.cachThuDiaChi("số 84, đường Yên Bình, Yên Nghĩa, Hà Nội")
        assertEquals("84", so)
        assertEquals(listOf("đường Yên Bình, Yên Nghĩa, Hà Nội", "đường Yên Bình, Hà Nội", "đường Yên Bình"), cach)

        val (cach2, so2) = TimDuong.cachThuDiaChi("Số 12 Hoà Bình, Tổ Hoà Bình, P. Yên Nghĩa, TP. Hà Nội, Việt Nam")
        assertEquals("12", so2)
        assertEquals("Hoà Bình, Phường Yên Nghĩa, Hà Nội", cach2[0])

        val (cach3, so3) = TimDuong.cachThuDiaChi("Ngõ 66 Yên Bình, Yên Nghĩa, Hà Nội")
        assertEquals(null, so3)
        assertTrue("Yên Bình, Yên Nghĩa, Hà Nội" in cach3)
        assertEquals("Ngõ 66 Yên Bình, Yên Nghĩa, Hà Nội", cach3[0])

        val (cach4, so4) = TimDuong.cachThuDiaChi("Ngõ 66, Yên Bình, Hà Nội")
        assertEquals(null, so4)
        assertTrue("Yên Bình, Hà Nội" in cach4)

        val (cach5, so5) = TimDuong.cachThuDiaChi("Hồ Gươm")
        assertEquals(null, so5)
        assertEquals(listOf("Hồ Gươm"), cach5)
    }

    @Test fun diaChiDayDu_timQuaPhoton_vaLocKetQuaLac() {
        val chu = "Số 17, ngõ 84, đường Yên Bình, Tổ 15, Yên Nghĩa, Hà Đông, Hà Nội"
        assertTrue(TimDuong.laDiaChiDayDu(chu))
        assertTrue(!TimDuong.laDiaChiDayDu("Bệnh viện Bạch Mai"))
        val (cach, duong, thieu) = TimDuong.cachThuPhoton(chu)
        assertEquals("đường Yên Bình", duong)
        assertEquals(listOf("số 17", "ngõ 84"), thieu)
        assertEquals("đường Yên Bình, Yên Nghĩa", cach[0])
        assertTrue("đường Yên Bình" in cach)

        val ds = listOf(
            DiaDiem("Đường song hành cao tốc Hưng Yên - Thái Bình", "Trung Nghĩa", 20.6, 106.2),
            DiaDiem("Ngõ 66 Đường Yên Bình", "Yên Nghĩa, Hà Nội", 20.945, 105.722),
            DiaDiem("Đường Yên Bình", "Yên Nghĩa, Hà Nội", 20.9447, 105.7217),
            DiaDiem("Đường Yên Bình", "Thái Nguyên", 21.6, 105.8),
        )
        val loc = TimDuong.locTheoDuong(ds, duong, chu)
        assertEquals(3, loc.size)
        assertEquals("Đường Yên Bình", loc[0].ten)
        assertEquals("Yên Nghĩa, Hà Nội", loc[0].diaChi)
    }

    /** Thử thật với Photon (bỏ qua nếu máy thử không có mạng). */
    @Test fun diaChiDayDu_photonThat() {
        val ds = try {
            TimDuong.timChinhXacPhoton("Số 17, ngõ 84, đường Yên Bình, Tổ 15, Yên Nghĩa, Hà Đông, Hà Nội", 20.96, 105.74)
        } catch (e: Exception) { null }
        Assume.assumeTrue(ds != null)
        println("Tìm đường: Photon, địa chỉ đầy đủ -> " + ds!!.take(3).joinToString { "${it.ten} (${it.diaChi}) ${it.lat},${it.lon}" })
        assertTrue(ds.isNotEmpty())
        assertTrue(ds[0].ten.contains("Yên Bình"))
        assertTrue(ds[0].lat in 20.9..21.0 && ds[0].lon in 105.6..105.8)
        assertTrue(ds[0].diaChi.contains("chưa có số 17, ngõ 84"))
    }

    @Test fun docNominatim_ghiChuSoNha() {
        val json = """[{"name":"Đường Yên Bình","display_name":"Đường Yên Bình, Phường Yên Nghĩa, Hà Nội, 13400, Việt Nam",
            "lat":"20.9447027","lon":"105.7216886"}]"""
        val ds = TimDuong.docNominatim(json, "84")
        assertEquals(1, ds.size)
        assertEquals("Đường Yên Bình", ds[0].ten)
        assertTrue(ds[0].diaChi.endsWith("Phường Yên Nghĩa, Hà Nội"))
        assertTrue(ds[0].diaChi.contains("chưa có số 84"))
        assertEquals(20.9447027, ds[0].lat, 1e-7)
    }

    @Test fun photon_boDuongSatDangXay() {
        val json = """{"features":[{"properties":{"name":"Đường sắt đô thị số 8","osm_key":"railway","osm_value":"construction"},
            "geometry":{"coordinates":[105.77,21.04]}},
            {"properties":{"name":"Đường Yên Bình","osm_key":"highway","osm_value":"residential","city":"Hà Nội"},
            "geometry":{"coordinates":[105.72,20.94]}}]}"""
        assertEquals(listOf("Đường Yên Bình"), TimDuong.docDiaDiem(json).map { it.ten })
    }

    @Test fun cameraTrenTuyen_chiLayCameraSatDuong_theoThuTu() {
        val t = tuyenThang()
        val mKinh = 111_320.0 * Math.cos(Math.toRadians(21.0))
        val kho = KhoDuLieu(
            listOf(
                Camera("xa", 21.0 + 1500 / mDo, 105.8 + 300 / mKinh, "toc_do", "cao", ""),   // đường song song cách 300 m
                Camera("sau", 21.0 + 2200 / mDo, 105.8 + 10 / mKinh, "den_do", "cao", ""),
                Camera("truoc", 21.0 + 800 / mDo, 105.8 - 20 / mKinh, "giam_sat", "vua", ""),
            ),
            emptyList(),
        )
        val ds = TimDuong.cameraTrenTuyen(t, kho)
        assertEquals(listOf("truoc", "sau"), ds.map { it.camera.id })
        assertEquals(800.0, ds[0].cachDauM, 15.0)
        assertEquals(2200.0, ds[1].cachDauM, 15.0)
    }

    @Test fun viTriTrenTuyen_vaLechTuyen() {
        val t = tuyenThang()
        val (cach, daDi) = TimDuong.viTriTrenTuyen(t, 21.0 + 1234 / mDo, 105.8)
        assertTrue(cach < 1.0)
        assertEquals(1234.0, daDi, 5.0)
        val mKinh = 111_320.0 * Math.cos(Math.toRadians(21.0))
        assertEquals(200.0, TimDuong.cachTuyen(t, 21.0 + 1000 / mDo, 105.8 + 200 / mKinh), 3.0)
    }

    @Test fun chuHienThi() {
        assertEquals("850 m", chuKm(847.0))
        assertEquals("9,1 km", chuKm(9090.0))
        assertEquals("14 phút", chuPhut(854.0))
        assertEquals("1 giờ 7 phút", chuPhut(4000.0))
        assertEquals("2,3", chuKmNgan(2300.0))
    }

    /** Thử thật trên mạng (Photon + OSRM) với dữ liệu camera Hà Nội. Máy chủ miễn phí bận thì bỏ qua, không tính là hỏng. */
    @Test fun thuThat_CauGiay_denBachMai() {
        val thuMuc = System.getenv("MUOI_DU_LIEU")
        val tep = thuMuc?.let { File(it, "ha-noi/camera.json") }
        Assume.assumeTrue(tep != null && tep.exists())
        val ds = try { TimDuong.timDiaDiem("Bệnh viện Bạch Mai", 21.03, 105.80) } catch (e: Exception) { null }
        Assume.assumeTrue(ds != null && ds.isNotEmpty())
        val den = ds!![0]
        println("Tìm đường: tìm thấy '${den.ten}' – ${den.diaChi} (${den.lat}, ${den.lon})")
        val cacTuyen = try { TimDuong.timTuyen(21.0455, 105.7835, den.lat, den.lon) } catch (e: Exception) { null }
        Assume.assumeTrue(cacTuyen != null && cacTuyen.isNotEmpty())
        val diaChi = try { TimDuong.timChinhXac("số 84, đường Yên Bình, Yên Nghĩa, Hà Nội", 21.03, 105.78) } catch (e: Exception) { null }
        println("Tìm đường: địa chỉ đầy đủ -> " + diaChi?.joinToString { "${it.ten} (${it.diaChi})" })
        val kho = KhoDuLieu(DocDuLieu.camera(tep!!.readText()), emptyList())
        for ((i, t) in cacTuyen!!.withIndex()) {
            val cam = TimDuong.cameraTrenTuyen(t, kho)
            println("Tìm đường: tuyến ${i + 1} · ${chuKm(t.quangDuongM)} · ${chuPhut(t.thoiGianS)} · qua ${t.qua} · ${cam.size} camera: " +
                cam.joinToString { "km ${chuKmNgan(it.cachDauM)} ${it.camera.loai} ${it.camera.moTa}" })
            assertTrue(t.quangDuongM in 5000.0..25000.0)
        }
    }
}
