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
        val kho = KhoDuLieu(DocDuLieu.camera(tep!!.readText()), emptyList())
        for ((i, t) in cacTuyen!!.withIndex()) {
            val cam = TimDuong.cameraTrenTuyen(t, kho)
            println("Tìm đường: tuyến ${i + 1} · ${chuKm(t.quangDuongM)} · ${chuPhut(t.thoiGianS)} · qua ${t.qua} · ${cam.size} camera: " +
                cam.joinToString { "km ${chuKmNgan(it.cachDauM)} ${it.camera.loai} ${it.camera.moTa}" })
            assertTrue(t.quangDuongM in 5000.0..25000.0)
        }
    }
}
