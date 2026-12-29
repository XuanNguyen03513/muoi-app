package vn.muoi.troly

/** Một lần đọc vị trí, không phụ thuộc Android (để thử được trên máy tính). */
class Diem(
    val lat: Double,
    val lon: Double,
    val tocDoKmh: Double?,     // null = chưa biết (vị trí từ Wi-Fi/mạng)
    val huong: Double?,        // độ, null = chưa biết (đứng yên)
    val lucMs: Long,           // thời điểm, mili giây
    val saiSoM: Double = 10.0,
    /** Thứ trong tuần (0 = thứ Hai) và phút trong ngày, giờ Việt Nam: để biết biển cấm theo giờ có đang áp dụng. */
    val thu: Int? = null,
    val phut: Int? = null,
)

/** Những điều bộ tính muốn Muối nói hoặc hiện lên màn hình. */
sealed class SuKien {
    /** buoc: 1 = cảnh báo xa (500 m, hoặc 800 m khi trên 90 km/h), 2 = gần (200 m), 3 = vừa qua. */
    /** oDuongDuoi: xe đang trên đường trên cao, có đường khác ngay bên dưới, camera đèn đỏ là của ngã tư bên dưới. */
    class CameraPhiaTruoc(val camera: Camera, val khoangCachM: Int, val buoc: Int, val oDuongDuoi: Boolean = false) : SuKien()
    /** Xe đang đi trên tuyến có camera mà nguồn chỉ ghi số km, chưa biết đúng chỗ. */
    class TrenTuyenCamera(val tuyen: TuyenCam) : SuKien()
    /** gioiHanKia: có đường khác chạy sát bên (trên cao / bên dưới) mà GPS không phân biệt được, giới hạn bên đó; null = chắc chắn. */
    class QuaTocDo(val gioiHan: Int, val tocDo: Int, val laUocTinh: Boolean, val gap: Boolean, val gioiHanKia: Int? = null) : SuKien()
    /** Tốc độ đã sát giới hạn (từ giới hạn trừ 5 km/h). */
    class SapQuaToc(val gioiHan: Int, val laUocTinh: Boolean) : SuKien()
    /** Đang ở vùng Muối thiếu dữ liệu: "camera" hoặc "duong" (không có cả giới hạn tốc độ). */
    class VungThieu(val loai: String) : SuKien()
    /** Vừa vào khu đông dân cư (đoán). */
    class VaoKhuDanCu(val gioiHan: Int, val laUocTinh: Boolean) : SuKien()
    /** Trường học / chợ phía trước. */
    class LuuYPhiaTruoc(val diem: DiemLuuY, val khoangCachM: Int) : SuKien()
    /** Xe vừa vào đoạn cấm vượt / đường cấm ô tô. conLaiM: còn bao nhiêu mét tới hết đoạn. */
    class VaoDoanCam(val doan: DoanCam, val conLaiM: Int, val denPhut: Int?) : SuKien()
    /** Sắp tới ngã tư có biển cấm đang áp dụng và/hoặc làn chỉ để rẽ. denPhut: giờ hết cấm (phút trong ngày) nếu biển theo giờ. */
    class NgaTuPhiaTruoc(val diem: DiemCam, val khoangCachM: Int, val cam: List<LuatCam>, val lan: List<String>?, val denPhut: Int?) : SuKien()
}

/** Tình hình hiện tại để vẽ lên màn hình. */
class TinhHinh(
    val gioiHan: Int?, val laUocTinh: Boolean,
    val cameraToi: Camera?, val khoangCachCameraM: Int?,
    /** Dòng nhắc ngã tư sắp tới, ví dụ "Cấm rẽ trái · 280 m". */
    val ngaTu: String? = null,
    /** Dòng "Đoạn cấm vượt · còn 1,2 km" khi xe đang ở trong đoạn cấm. */
    val doanCam: String? = null,
    /** Dòng "Quốc lộ 2: nhiều camera, chưa rõ chỗ" khi xe đang trên tuyến có camera chỉ biết số km. */
    val tuyenCam: String? = null,
)

/**
 * Bộ tính cảnh báo. Mỗi lần có vị trí mới thì gọi xuLy().
 *
 * Camera: dữ liệu không ghi camera nhìn hướng nào, nên chỉ báo khi camera nằm PHÍA TRƯỚC đầu xe
 * (lệch dưới 35°) và khoảng cách đang giảm. Mỗi camera báo tối đa 3 lần: xa, gần, đã qua.
 * Đi xa hơn 1,5 km thì quên camera đó, để lần sau quay lại vẫn được báo.
 *
 * Tốc độ: tìm đoạn đường gần nhất (trong 25 m) có hướng trùng hướng xe.
 * Tới sát giới hạn (từ giới hạn trừ 5 km/h) liên tục 2 giây thì nhắc sớm một lần ("Anh yêu, nhẹ chân ga, sắp quá tốc độ cho phép 60 ki lô mét trên giờ");
 * nhắc sớm lại khi sang đường có giới hạn khác, hoặc đã giảm dưới giới hạn trừ 10 km/h và cách lần trước 3 phút.
 * Vượt giới hạn liên tục 2 giây thì nhắc; còn vượt thì 30 giây nhắc lại (15 giây nếu vượt quá 20 km/h, nhắc gấp).
 * Sang đường giới hạn thấp hơn mà vẫn vượt thì nhắc ngay sau 2 giây.
 */
class DongCo(private val kho: KhoDuLieu, private val nguongDoiTang: Double = 120.0) {
    private class TheoDoi(var buocDaBao: Int = 0, var ganNhatM: Double = Double.MAX_VALUE, var daBaoQua: Boolean = false)

    private val theoDoi = HashMap<String, TheoDoi>()
    private val ngaTu = NhacNgaTu(kho)
    private val doanCam = NhacDoanCam(kho)
    private var doanHienTai: DoanDuong? = null
    private var lucBatDauVuot: Long? = null
    private var lucNhacTocDo: Long? = null
    private var lanDoanKhac = 0
    private var mTuLanDo = 0.0                     // quãng đã chạy từ lần cuối nhận ra đường đang đi
    private var bangChungKhacTang = 0.0
    private var satBen: DoanDuong? = null          // đường khác chạy sát bên, kết quả của lần timDoan gần nhất
    private var duongSatBen: DoanDuong? = null
    private var satBenCao: DoanDuong? = null       // như trên, nhưng là đường có giới hạn cao nhất (kể cả đường có nối với đường đang đi)
    private var duongSatBenCao: DoanDuong? = null
    private var lucNoiKhongChac = Long.MIN_VALUE / 2
    private var lucBatDauThap: Long? = null
    private var lucNoiCamera = Long.MIN_VALUE / 2
    private var lucNoiDaQua = Long.MIN_VALUE / 2
    private var lucBatDauSat: Long? = null
    private var daNhacSapToi: Int? = null          // giới hạn đã nhắc "sắp tới"
    private var lucNhacSapToi: Long? = null
    private var gioiHanDaNhac: Int? = null         // giới hạn lần nhắc quá tốc độ gần nhất
    private var gioiHanVuot: Int? = null           // giới hạn đang bị vượt
    private var lucDiemTruoc = Long.MIN_VALUE / 2
    private var quangNgoaiKdcM = 0.0               // quãng vừa đi ngoài khu đông dân cư
    private var diemTruoc: Diem? = null
    private val luuY = NhacLuuY(kho)
    private val nhacTuyen = NhacTuyen(kho)

    var tinhHinh = TinhHinh(null, false, null, null); private set

    fun xuLy(d: Diem): List<SuKien> {
        // Vị trí kém (theo mạng, hoặc sai số lớn) không dùng để cảnh báo: dễ báo nhầm và làm hỏng phần theo dõi camera.
        if (d.tocDoKmh == null || d.saiSoM > 60) {
            if (d.lucMs - lucDiemTruoc > 5000) tinhHinh = TinhHinh(null, false, null, null)
            return emptyList()
        }
        if (d.lucMs - lucDiemTruoc > 5000) { doanHienTai = null; lanDoanKhac = 0; duongSatBen = null; duongSatBenCao = null }
        // Đồng hồ điện thoại bị chỉnh lùi: quên các mốc giờ cũ, nếu không Muối sẽ im lặng tới khi đồng hồ đuổi kịp.
        if (d.lucMs < lucDiemTruoc - 1000) {
            val cu = Long.MIN_VALUE / 2
            lucNoiCamera = cu; lucNoiDaQua = cu; lucNoiKhongChac = cu
            lucNhacTocDo = null; lucNhacSapToi = null; lucBatDauSat = null; lucBatDauVuot = null; lucBatDauThap = null
        }
        val ra = ArrayList<SuKien>()
        val tocDo = d.tocDoKmh
        val coHuong = d.huong != null && tocDo >= 8   // dưới 8 km/h hướng GPS rất nhiễu

        // ---- Giới hạn tốc độ của đoạn đường đang đi ----
        // GPS kém kéo dài (sai số 30–60 m): đã chạy 300 m mà chưa dò lại được đường thì bỏ giới hạn cũ, không nhắc theo đường đã rời.
        if (d.saiSoM <= 30) mTuLanDo = 0.0
        else {
            mTuLanDo += tocDo / 3.6 * ((d.lucMs - lucDiemTruoc).coerceIn(0, 5000) / 1000.0)
            if (mTuLanDo > 300) { doanHienTai = null; lanDoanKhac = 0; duongSatBen = null; duongSatBenCao = null; bangChungKhacTang = 0.0 }
        }
        if (coHuong && d.saiSoM <= 30) {
            val moi = timDoan(d)
            duongSatBen = satBen; duongSatBenCao = satBenCao
            if (moi === doanHienTai || doanHienTai == null) { doanHienTai = moi ?: doanHienTai; lanDoanKhac = 0 }
            else if (moi != null && ++lanDoanKhac >= 2) { doanHienTai = moi; lanDoanKhac = 0 }  // đổi đường phải thấy 2 lần liên tiếp
            else if (moi == null && ++lanDoanKhac >= 5) { doanHienTai = null; lanDoanKhac = 0 }
        }
        val doan = doanHienTai
        // Mất GPS quá 5 giây (hầm, gầm cầu): đếm lại từ đầu, không dùng thời điểm cũ.
        if (d.lucMs - lucDiemTruoc > 5000) { lucBatDauSat = null; lucBatDauVuot = null }
        lucDiemTruoc = d.lucMs
        if (doan != null && d.tocDoKmh != null) {
            val vuot = tocDo - doan.gioiHan
            // Nhắc sớm khi tới sát giới hạn. Nhắc lại khi: sang đường giới hạn thấp hơn (sau ít nhất 1 phút) hoặc cao hơn (3 phút),
            // hoặc đã giảm dưới giới hạn trừ 10 và cách lần trước ít nhất 3 phút (đi phố dừng-chạy không bị nhắc mỗi ngã tư).
            val tuLanTruoc = d.lucMs - (lucNhacSapToi ?: Long.MIN_VALUE / 2)
            if (daNhacSapToi != null && ((doan.gioiHan < daNhacSapToi!! && tuLanTruoc >= 60_000) || (doan.gioiHan > daNhacSapToi!! && tuLanTruoc >= 180_000) || (vuot < -10 && tuLanTruoc >= 180_000))) daNhacSapToi = null
            if (vuot >= -5 && vuot <= 0.5) {
                val bd = lucBatDauSat ?: d.lucMs.also { lucBatDauSat = it }
                if (d.lucMs - bd >= 2000 && daNhacSapToi == null) {
                    ra.add(SuKien.SapQuaToc(doan.gioiHan, doan.laUocTinh))
                    daNhacSapToi = doan.gioiHan
                    lucNhacSapToi = d.lucMs
                }
            } else lucBatDauSat = null
            if (vuot > 0.5) {
                if (daNhacSapToi != doan.gioiHan) { daNhacSapToi = doan.gioiHan; lucNhacSapToi = d.lucMs }  // đã vượt thì không nhắc "sắp tới" nữa
                // Sang đường có giới hạn thấp hơn mà vẫn đang vượt: đếm lại 2 giây rồi nhắc ngay, không chờ 30 giây.
                val giamGioiHan = gioiHanDaNhac?.let { doan.gioiHan < it } ?: false
                if (giamGioiHan && gioiHanVuot != doan.gioiHan) lucBatDauVuot = null
                gioiHanVuot = doan.gioiHan
                val batDau = lucBatDauVuot ?: d.lucMs.also { lucBatDauVuot = it }
                val du2Giay = d.lucMs - batDau >= 2000
                val gap = vuot > 20
                val choNhacLai = if (gap) 15_000 else 30_000
                // Đường sát bên cho phép tốc độ này: không quả quyết, nói một lần rồi 3 phút sau mới nói lại.
                val kia = duongSatBenCao?.gioiHan?.takeIf { tocDo <= it + 0.5 }
                if (kia != null) {
                    if (du2Giay && d.lucMs - lucNoiKhongChac >= 180_000) {
                        ra.add(SuKien.QuaTocDo(doan.gioiHan, tocDo.toInt(), doan.laUocTinh, false, kia)); lucNoiKhongChac = d.lucMs
                    }
                } else if (du2Giay && (giamGioiHan || d.lucMs - (lucNhacTocDo ?: Long.MIN_VALUE / 2) >= choNhacLai)) {
                    ra.add(SuKien.QuaTocDo(doan.gioiHan, tocDo.toInt(), doan.laUocTinh, gap))
                    lucNhacTocDo = d.lucMs
                    gioiHanDaNhac = doan.gioiHan
                }
            } else {
                lucBatDauVuot = null; gioiHanVuot = null
                // Muối tưởng xe đang trên cao nhưng có thể xe ở đường bên dưới, nơi giới hạn thấp hơn và đang bị vượt.
                val thap = duongSatBen?.takeIf { doan.loaiDuong == 0 && it.loaiDuong in 1..3 && tocDo > it.gioiHan + 2 }
                if (thap == null) lucBatDauThap = null
                else {
                    val bd = lucBatDauThap ?: d.lucMs.also { lucBatDauThap = it }
                    if (d.lucMs - bd >= 5000 && d.lucMs - lucNoiKhongChac >= 180_000) {
                        ra.add(SuKien.QuaTocDo(thap.gioiHan, tocDo.toInt(), thap.laUocTinh, false, doan.gioiHan)); lucNoiKhongChac = d.lucMs
                    }
                }
            }
        }

        val trenCaoToc = doan != null && doan.loaiDuong == 0 && !doan.laNhanh
        // ---- Camera phía trước ----
        val nguongXa = if (tocDo > 90) 800.0 else 500.0
        var toi: Camera? = null; var toiM = Double.MAX_VALUE
        val ganDay = kho.cameraGan(d.lat, d.lon)
        val conGan = HashSet<String>()
        val phia = ArrayList<Pair<Camera, Double>>()      // các camera ở phía trước
        var vuaQua: SuKien.CameraPhiaTruoc? = null
        for (c in ganDay) {
            val m = HinhHoc.khoangCach(d.lat, d.lon, c.lat, c.lon)
            if (m > 1500) continue
            conGan.add(c.id)
            val td = theoDoi.getOrPut(c.id) { TheoDoi() }
            // Đã ra xa chỗ gần nhất hơn 300 m (quay đầu, đi vòng): coi như chưa báo, để lần quay lại vẫn được báo.
            if (m > td.ganNhatM + 300) { td.ganNhatM = m; td.buocDaBao = 0; td.daBaoQua = false }
            val lech = if (coHuong) HinhHoc.lech(d.huong!!, HinhHoc.huong(d.lat, d.lon, c.lat, c.lon)) else 180.0
            // Phía trước: lệch hướng nhỏ VÀ cách đường thẳng trước đầu xe không quá 60 m (45 m khi đã gần)
            // (bớt báo nhầm camera ở đường song song).
            val lechNgangM = m * Math.sin(Math.toRadians(lech))
            val phiaTruoc = coHuong && lech <= (if (m < 80) 60.0 else 35.0) && lechNgangM <= (if (m <= 200) LECH_GAN_M else LECH_XA_M)
            val dangToiGan = m < td.ganNhatM + 5
            if (m < td.ganNhatM) td.ganNhatM = m

            if (phiaTruoc && dangToiGan) { phia.add(c to m); if (m < toiM) { toi = c; toiM = m } }

            // Đã qua: từng tới gần dưới 80 m, nay đã xa hơn chỗ gần nhất 40 m (hoặc camera đã ở sau lưng).
            if (td.buocDaBao >= 1 && !td.daBaoQua && td.ganNhatM < 80 &&
                (m > td.ganNhatM + 40 || (coHuong && m < 150 && HinhHoc.lech(d.huong!!, HinhHoc.huong(d.lat, d.lon, c.lat, c.lon)) > 110))
            ) {
                td.daBaoQua = true
                vuaQua = SuKien.CameraPhiaTruoc(c, m.toInt(), 3)
            }
        }
        // Quên camera đã ra xa (ngoài 1,5 km).
        theoDoi.keys.retainAll(conGan)

        val c = toi
        // Camera gần nhất còn cần báo (không chỉ camera đứng đầu: hai camera sát nhau thì camera sau vẫn được báo kịp).
        for ((k, m) in phia.sortedBy { it.second }) {
            val buoc = when {
                m <= 200 -> 2
                m <= nguongXa && m > 250 -> 1
                else -> 0
            }
            if (buoc <= theoDoi.getValue(k.id).buocDaBao) continue
            // Phố dày camera: còn camera khác ở gần hơn thì khoan báo xa, tới lượt sẽ báo.
            if (buoc == 1 && phia.any { it.second < m - 80 }) continue
            // Trong phố vừa nhắc một camera chưa tới 20 giây: khoan báo xa camera tiếp theo (báo gần thì luôn báo).
            if (buoc == 1 && tocDo <= 55 && d.lucMs - lucNoiCamera < 20_000) continue
            lucNoiCamera = d.lucMs
            theoDoi.getValue(k.id).buocDaBao = buoc
            // Nhiều camera cùng một ngã tư: nói một lần. Camera khác loại (tốc độ, đèn đỏ) thì vẫn báo riêng.
            for (x in ganDay) if (x !== k && (x.loai == k.loai || x.loai == "giam_sat") &&
                HinhHoc.khoangCach(x.lat, x.lon, k.lat, k.lon) <= 80) theoDoi[x.id]?.let { it.buocDaBao = maxOf(it.buocDaBao, buoc); it.daBaoQua = true }
            ra.add(0, SuKien.CameraPhiaTruoc(k, m.toInt(), buoc, k.loai == "den_do" && trenCaoToc && duongSatBen != null))
            break
        }
        // "Đã qua camera": không nói khi phía trước lại sắp có camera khác, hoặc vừa nói chưa tới 1 phút rưỡi.
        vuaQua?.let { if (phia.none { p -> p.second <= nguongXa } && d.lucMs - lucNoiDaQua >= 90_000) { ra.add(it); lucNoiDaQua = d.lucMs } }

        // ---- Ngã tư phía trước: biển cấm rẽ, cấm quay đầu, làn chỉ để rẽ ----
        ngaTu.xuLy(d, coHuong, if (doan == null) null else doan.loaiDuong == 0)?.let { ra.add(it) }
        doanCam.xuLy(d, coHuong)?.let { ra.add(it) }
        val nt = ngaTu.dangToi?.let { (diem, m) ->
            MoTaNgaTu.ngan(diem, diem.cam.filter { it.apDung(d.thu, d.phut) }) + " · " + m + " m"
        }

        // ---- Vào khu đông dân cư (đoán theo mật độ đường): nhắc khi đã đi ngoài khu ít nhất 2 km ----
        // Chỉ cộng khi xe đang chạy trên đường biết là ngoài khu dân cư (đứng yên thì GPS trôi, không cộng); mỗi bước tối đa 300 m.
        diemTruoc?.let { p ->
            if (doan != null && doan.co and 2 == 0 && tocDo >= 8) quangNgoaiKdcM += minOf(300.0, HinhHoc.khoangCach(p.lat, p.lon, d.lat, d.lon))
        }
        diemTruoc = d
        if (doan != null && doan.co and 2 != 0 && doan.loaiDuong != 0) {
            if (quangNgoaiKdcM >= 2000) ra.add(SuKien.VaoKhuDanCu(doan.gioiHan, doan.laUocTinh))
            quangNgoaiKdcM = 0.0
        }

        vungThieu(d, tocDo)?.let { ra.add(it) }
        nhacTuyen.xuLy(d, coHuong)?.let { ra.add(it) }

        // ---- Trường học, chợ phía trước ----
        // Trên làn chính cao tốc (kể cả đường trên cao) thì trường, chợ ở đường bên dưới không liên quan: không nhắc.
        luuY.xuLy(d, coHuong && !trenCaoToc)?.let { ra.add(it) }

        val dc = doanCam.dangTrong?.let { (dc, con) ->
            (if (dc.loai == "cam_vuot") "Đoạn cấm vượt" else "Đường cấm ô tô") + " · còn " +
                (if (con >= 1000) String.format(java.util.Locale.US, "%.1f km", con / 1000.0).replace('.', ',') else "$con m")
        }
        tinhHinh = TinhHinh(doan?.gioiHan, doan?.laUocTinh ?: false, c, c?.let { toiM.toInt() }, nt, dc,
            nhacTuyen.dangDi?.let { it.tenNoi + (if (it.nhieu) ": nhiều camera" else ": có camera") + ", chưa rõ chỗ" })
        return ra
    }

    // ---- Vùng thiếu dữ liệu: nói thật một lần, để anh không tưởng im lặng là an toàn ----
    private var quangKhongDuongM = 0.0
    private var daBaoKhongDuong = false
    private var daBaoKhongCamera = false
    private var quangXetCameraM = 0.0

    private fun vungThieu(d: Diem, tocDo: Double): SuKien.VungThieu? {
        if (tocDo < 8) return null
        val buocM = tocDo / 3.6
        if (kho.doan.isNotEmpty()) {
            if (doanHienTai != null) { quangKhongDuongM = 0.0; daBaoKhongDuong = false }
            else if (kho.doanGan(d.lat, d.lon).isEmpty()) quangKhongDuongM += buocM
            if (quangKhongDuongM >= 2000 && !daBaoKhongDuong) { daBaoKhongDuong = true; daBaoKhongCamera = true; return SuKien.VungThieu("duong") }
        }
        if (kho.cameras.isEmpty()) return null
        quangXetCameraM += buocM
        if (quangXetCameraM < 500) return null
        quangXetCameraM = 0.0
        val gan = kho.cameras.minOf { HinhHoc.khoangCach(d.lat, d.lon, it.lat, it.lon) }
        // Đã vào lại vùng có dữ liệu: lần sau ra vùng thiếu thì nói lại.
        if (gan < 10_000) daBaoKhongCamera = false
        if (gan > 15_000 && !daBaoKhongCamera) { daBaoKhongCamera = true; return SuKien.VungThieu("camera") }
        return null
    }

    /** Hai đoạn đường có nối vào nhau không (đầu đoạn này chạm đoạn kia). */
    private fun noiNhau(a: DoanDuong, b: DoanDuong): Boolean {
        fun cham(x: DoanDuong, y: DoanDuong) = intArrayOf(0, x.lat.size - 1).any { k ->
            (1 until y.lat.size).any { i ->
                HinhHoc.toiDoan(x.lat[k] / 1e5, x.lon[k] / 1e5, y.lat[i - 1] / 1e5, y.lon[i - 1] / 1e5, y.lat[i] / 1e5, y.lon[i] / 1e5).first < 4
            }
        }
        return cham(a, b) || cham(b, a)
    }

    /** Đoạn đường gần nhất trong 25 m, cùng hướng với xe (đường một chiều phải đúng chiều). */
    private fun timDoan(d: Diem): DoanDuong? {
        var tot: DoanDuong? = null; var diemTot = Double.MAX_VALUE
        val gioiHanM = 25.0 + (d.saiSoM - 10).coerceIn(0.0, 15.0)
        val cu = doanHienTai
        var thoCungTang = Double.MAX_VALUE; var thoKhacTang = Double.MAX_VALUE; var khacTang: DoanDuong? = null
        val thay = ArrayList<Pair<DoanDuong, Double>>()
        for (doan in kho.doanGan(d.lat, d.lon)) {
            var nho = Double.MAX_VALUE
            for (i in 1 until doan.lat.size) {
                val (m, h) = HinhHoc.toiDoan(d.lat, d.lon,
                    doan.lat[i - 1] / 1e5, doan.lon[i - 1] / 1e5, doan.lat[i] / 1e5, doan.lon[i] / 1e5)
                if (m > gioiHanM) continue
                val lechXuoi = HinhHoc.lech(d.huong!!, h)
                val lech = if (doan.motChieu) lechXuoi else minOf(lechXuoi, 180 - lechXuoi)
                if (lech > 35) continue
                // Điểm: càng gần càng tốt; lệch hướng và đường nhánh bị cộng thêm.
                nho = minOf(nho, m + lech * 0.3 + (if (doan.laNhanh) 8 else 0))
            }
            if (nho == Double.MAX_VALUE) continue
            thay.add(doan to nho)
            if (cu != null) {
                // "Khác": không nối với đường đang đi, và khác tầng hoặc khác giới hạn (đường gom, đường bên dưới).
                if (doan === cu || ((doan.loaiDuong == 0) == (cu.loaiDuong == 0) && doan.gioiHan == cu.gioiHan) || noiNhau(cu, doan)) thoCungTang = minOf(thoCungTang, nho)
                else if (nho < thoKhacTang) { thoKhacTang = nho; khacTang = doan }
            }
            // Xe đi liền mạch: ưu tiên đoạn đang đi và đoạn nối vào nó. Đang trên cao tốc/đường trên cao mà
            // nhảy xuống đường chạy song song bên dưới (hoặc ngược lại) thì phải chắc hơn mới đổi.
            if (cu != null) nho += when {
                doan === cu -> -8.0
                noiNhau(cu, doan) -> -6.0
                (cu.loaiDuong == 0) != (doan.loaiDuong == 0) -> 10.0
                else -> 0.0
            }
            if (nho < diemTot) { diemTot = nho; tot = doan }
        }
        // Đường trên cao và đường bên dưới chạy song song (Vành đai 3): một lần đo không phân biệt được,
        // nên cộng dồn bằng chứng qua nhiều giây. Chạy nhanh hơn hẳn giới hạn đường dưới cũng là một bằng chứng.
        val kt = khacTang
        val thoCu = thay.firstOrNull { it.first === cu }?.second
        satBenCao = if (cu == null || thoCu == null) null else
            thay.filter { it.first.gioiHan > cu.gioiHan && it.first.loaiDuong <= 3 && it.second < thoCu + 12 }.maxByOrNull { it.first.gioiHan }?.first
        satBen = kt?.takeIf { it.gioiHan != cu?.gioiHan && it.loaiDuong <= 3 && thoKhacTang < thoCungTang + 12 }
        if (cu == null || kt == null || tot == null || tot === kt) bangChungKhacTang = 0.0
        else {
            val v = d.tocDoKmh ?: 0.0
            val them = if (v > cu.gioiHan + 10 && v <= kt.gioiHan + 5) 5.0 else 0.0
            bangChungKhacTang = maxOf(0.0, bangChungKhacTang + thoCungTang - thoKhacTang - 1 + them)
            if (bangChungKhacTang > nguongDoiTang) { bangChungKhacTang = 0.0; lanDoanKhac = 1; return kt }
        }
        return tot
    }

    companion object {
        const val LECH_XA_M = 60.0
        const val LECH_GAN_M = 45.0
    }
}
