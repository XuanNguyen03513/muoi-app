package vn.muoi.troly

import android.content.Context
import android.location.Location
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Trạng thái chung giữa màn hình và dịch vụ chuyến đi. Chỉ nằm trong bộ nhớ điện thoại. */
object TrangThai {
    val viTri = MutableStateFlow<Location?>(null)
    val dangChay = MutableStateFlow(false)
    /** Lý do dịch vụ phải dừng (nếu có), để màn hình báo cho chủ xe. */
    val loi = MutableStateFlow<String?>(null)
    /** Lỗi giọng nói (ví dụ máy chưa có giọng tiếng Việt). */
    val loiGiong = MutableStateFlow<String?>(null)
    /** Âm lượng phương tiện đang tắt: Muối nói mà anh không nghe được. */
    val amLuongTat = MutableStateFlow(false)
    /** Giới hạn tốc độ và camera sắp tới, để vẽ lên màn hình. */
    val tinhHinh = MutableStateFlow<TinhHinh?>(null)
    /** Dòng mô tả dữ liệu đang dùng, ví dụ "299 camera · cập nhật 16/12 08:25". */
    val moTaDuLieu = MutableStateFlow("Đang nạp dữ liệu…")
    /** Danh sách camera để chấm lên bản đồ. */
    val cameras = MutableStateFlow<List<Camera>>(emptyList())

    /** Điểm đến đã chọn và các tuyến tính được (tuyến 0 là tuyến được chọn sẵn). */
    val diemDen = MutableStateFlow<DiaDiem?>(null)
    /** Các điểm dừng giữa đường (tối đa 3), theo thứ tự đi. */
    val diemDung = MutableStateFlow<List<DiaDiem>>(emptyList())
    /** Số điểm dừng đã tới (khi đang đi). */
    val diemDungDaQua = MutableStateFlow(0)
    /** Đang chọn điểm dừng: ô tìm kiếm và nhấn giữ bản đồ sẽ thêm điểm dừng thay vì đổi điểm đến. */
    val dangThemDiemDung = MutableStateFlow(false)
    val cacTuyen = MutableStateFlow<List<Tuyen>>(emptyList())
    val tuyenChon = MutableStateFlow(0)
    /** Đang tính tuyến / lỗi khi tính tuyến (mất mạng, máy chủ bận). */
    val dangTinhTuyen = MutableStateFlow(false)
    val loiTuyen = MutableStateFlow<String?>(null)
}

/** Giữ một bản dữ liệu dùng chung cho cả màn hình và dịch vụ, nạp một lần. */
object DuLieuChung {
    @Volatile var kho: KhoDuLieu? = null; private set
    private var dangNap = false
    private const val LAN_KIEM_TRA = "lan_kiem_tra_du_lieu"

    /** Nạp từ máy (nếu đã có), rồi nếu đã hơn 12 giờ chưa kiểm tra thì tải bản mới. Chạy ở luồng riêng. */
    fun napNeuCan(ngu: Context, batBuocKiemTra: Boolean = false) {
        val app = ngu.applicationContext
        synchronized(this) {
            if (dangNap) return
            val k = kho
            val lanTruoc = app.getSharedPreferences("cai_dat", 0).getLong(LAN_KIEM_TRA, 0)
            val canTai = batBuocKiemTra || System.currentTimeMillis() - lanTruoc > 12 * 3600_000L
            if (k != null && !canTai) return
            dangNap = true
        }
        Thread {
            val tai = TaiDuLieu(File(app.filesDir, "du_lieu"))
            try {
                var k = kho
                if (k == null) { k = tai.docTatCa(); if (k.cameras.isNotEmpty() || k.doan.isNotEmpty()) datKho(k, null, tai.lucCapNhat()) }
                val lanTruoc = app.getSharedPreferences("cai_dat", 0).getLong(LAN_KIEM_TRA, 0)
                if (batBuocKiemTra || k.doan.isEmpty() || k.bienCam.isEmpty() || k.tram.isEmpty() || k.tuyenCam.isEmpty() || System.currentTimeMillis() - lanTruoc > 12 * 3600_000L) {
                    TrangThai.moTaDuLieu.value = "Đang tải dữ liệu mới…"
                    val kq = tai.capNhat(coWifi(app))
                    if (kq.loi == null) {     // còn lỗi thì lần mở app sau thử lại, không chờ 12 giờ
                        app.getSharedPreferences("cai_dat", 0).edit().putLong(LAN_KIEM_TRA, System.currentTimeMillis()).apply()
                    }
                    if (kq.coMoi || (k.cameras.isEmpty() && k.doan.isEmpty())) k = tai.docTatCa()
                    datKho(k, kq, tai.lucCapNhat())
                }
            } catch (e: Throwable) {
                TrangThai.moTaDuLieu.value = "Lỗi dữ liệu: ${e.javaClass.simpleName}"
            } finally {
                synchronized(this) { dangNap = false }
            }
        }.start()
    }

    private fun datKho(k: KhoDuLieu, kq: TaiDuLieu.KetQua?, lucCapNhat: String?) {
        kho = k
        TrangThai.cameras.value = k.cameras
        val luc = lucCapNhat?.let { chuoiNgay(it) }
        TrangThai.moTaDuLieu.value = buildString {
            append("${k.cameras.size} camera · ${k.doan.size / 1000} nghìn đoạn đường")
            if (k.bienCam.isNotEmpty()) append(" · ${k.bienCam.size} ngã tư có biển/làn")
            if (k.tram.isNotEmpty()) append(" · ${k.tram.count { it.loai == "xang" }} cây xăng")
            if (luc != null) append(" · cập nhật $luc")
            if (kq?.loi != null) append(" · lỗi tải: ${kq.loi}")
            if (k.doan.isEmpty()) append(" · CHƯA tải được giới hạn tốc độ")
        }
    }

    private fun chuoiNgay(s: String) = try {
        val d: Date = SimpleDateFormat("yyyy-MM-dd'T'HH:mmXXX", Locale.US).parse(s)!!
        SimpleDateFormat("dd/MM HH:mm", Locale.US).format(d)
    } catch (e: Exception) { s }

    private fun coWifi(ngu: Context): Boolean {
        val cm = ngu.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val kn = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return kn.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
