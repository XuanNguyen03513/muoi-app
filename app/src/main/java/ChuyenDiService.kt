package vn.muoi.troly

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Dịch vụ chạy nền trong suốt chuyến đi: đọc GPS mỗi giây.
 * Android 12 trở lên không cho tự khởi động từ nền, nên chủ xe bấm "Bắt đầu chuyến đi".
 */
class ChuyenDiService : Service(), LocationListener {

    private val gps by lazy { getSystemService(Context.LOCATION_SERVICE) as LocationManager }
    private var dangNghe = false
    private var giong: Giong? = null
    private val cauNoi = CauNoi()
    @Volatile private var dongCo: DongCo? = null
    private var daChao = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val cd = getSharedPreferences("cai_dat", 0)
        cauNoi.cheDo = try { CheDo.valueOf(cd.getString("che_do", CheDo.THUONG.name)!!) } catch (e: Exception) { CheDo.THUONG }
        cauNoi.coKhach = cd.getBoolean("co_khach", false)
        giong = Giong(this) { loi ->
            TrangThai.loiGiong.value = loi
            if (loi == null && !daChao) { daChao = true; giong?.noi(cauNoi.chao()) }
        }
        DuLieuChung.napNeuCan(this) { kho -> dongCo = DongCo(kho) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DUNG) {
            dungHan()
            return START_NOT_STICKY
        }
        // Phải gọi startForeground ngay. Nếu Android không cho (thiếu quyền, bị chặn khi khởi động lại từ nền) thì dừng êm, không văng app.
        try {
            ServiceCompat.startForeground(
                this, 1, taoThongBao(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            )
        } catch (e: Exception) {
            TrangThai.loi.value = "Android không cho chạy theo dõi chuyến đi. Anh mở app và bấm Bắt đầu lại."
            dungHan()
            return START_NOT_STICKY
        }
        if (!dangNghe) batDauNgheGps()
        return START_STICKY
    }

    private fun batDauNgheGps() {
        try {
            // Lấy vị trí gần nhất để bản đồ nhảy tới ngay, trong lúc chờ GPS bắt vệ tinh.
            val cacNguon = NGUON.filter { gps.allProviders.contains(it) }
            val cu = cacNguon.mapNotNull { gps.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (cu != null && TrangThai.viTri.value == null) TrangThai.viTri.value = cu

            // Nghe cả ba nguồn: GPS (vệ tinh, chính xác nhất, có tốc độ),
            // "fused" (Android tự gộp GPS + Wi-Fi + trạm điện thoại, Android 12 trở lên),
            // và mạng (Wi-Fi/trạm điện thoại: có vị trí ngay cả trong nhà, nhưng kém chính xác).
            if (cacNguon.isEmpty()) throw IllegalArgumentException()
            for (nguon in cacNguon) {
                gps.requestLocationUpdates(nguon, 1000L, 0f, this, Looper.getMainLooper())
            }
            dangNghe = true
            TrangThai.loi.value = null
            TrangThai.dangChay.value = true
        } catch (e: SecurityException) {
            TrangThai.loi.value = "Muối chưa được cấp quyền vị trí."
            dungHan()
        } catch (e: IllegalArgumentException) {
            TrangThai.loi.value = "Điện thoại không có nguồn vị trí nào."
            dungHan()
        }
    }

    private fun taoThongBao() = run {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(KENH, "Chuyến đi", NotificationManager.IMPORTANCE_LOW)
        )
        val moApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val ketThuc = PendingIntent.getService(
            this, 1,
            Intent(this, ChuyenDiService::class.java).setAction(DUNG),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        NotificationCompat.Builder(this, KENH)
            .setSmallIcon(R.drawable.ic_thong_bao)
            .setContentTitle("Muối đang đi cùng bố ku Hải")
            .setContentText("Đang theo dõi camera và tốc độ")
            .setContentIntent(moApp)
            .addAction(0, "Kết thúc chuyến đi", ketThuc)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private var lucCoGps = 0L

    override fun onLocationChanged(viTri: Location) {
        val laGps = viTri.provider == LocationManager.GPS_PROVIDER
        if (laGps) lucCoGps = viTri.elapsedRealtimeNanos
        // Đang có GPS tốt (dưới 5 giây) thì bỏ qua vị trí kém chính xác từ mạng, tránh chấm xe nhảy lung tung.
        if (!laGps && lucCoGps != 0L && viTri.elapsedRealtimeNanos - lucCoGps < 5_000_000_000L) return
        TrangThai.viTri.value = viTri
        LoTrinh.khiCoViTri(viTri)?.let { giong?.noi(it) }
        canhBao(viTri)
    }

    /** Đưa vị trí vào bộ tính; điều gì cần nói thì đọc lên. */
    private fun canhBao(l: Location) {
        val dc = dongCo ?: return
        val d = Diem(
            lat = l.latitude, lon = l.longitude,
            tocDoKmh = if (l.hasSpeed()) l.speed * 3.6 else null,
            huong = if (l.hasBearing() && l.hasSpeed() && l.speed > 1.5f) l.bearing.toDouble() else null,
            lucMs = l.elapsedRealtimeNanos / 1_000_000,
            saiSoM = if (l.hasAccuracy()) l.accuracy.toDouble() else 50.0,
            thu = GIO_VN.run { timeInMillis = System.currentTimeMillis(); (get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 },
            phut = GIO_VN.run { get(java.util.Calendar.HOUR_OF_DAY) * 60 + get(java.util.Calendar.MINUTE) },
        )
        val suKien = try { dc.xuLy(d) } catch (e: Exception) { emptyList() }
        TrangThai.tinhHinh.value = dc.tinhHinh
        for (s in suKien) when (s) {
            is SuKien.CameraPhiaTruoc -> giong?.noi(cauNoi.camera(s), gap = s.buoc == 2)
            is SuKien.QuaTocDo -> giong?.noi(cauNoi.tocDo(s), gap = s.gap)
            is SuKien.NgaTuPhiaTruoc -> giong?.noi(cauNoi.ngaTu(s))
            is SuKien.SapQuaToc -> giong?.noi(cauNoi.sapQuaToc(s))
            is SuKien.VaoKhuDanCu -> giong?.noi(cauNoi.vaoKhuDanCu(s))
            is SuKien.LuuYPhiaTruoc -> giong?.noi(cauNoi.luuY(s))
            is SuKien.VaoDoanCam -> giong?.noi(cauNoi.doanCam(s), gap = s.doan.loai == "cam_o_to")
        }
    }

    // Khi người dùng tắt/bật GPS giữa chuyến: không văng app (Android cũ đòi có các hàm này).
    override fun onProviderDisabled(provider: String) {}
    override fun onProviderEnabled(provider: String) {}

    private fun dungHan() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (dangNghe) gps.removeUpdates(this)
        dangNghe = false
        TrangThai.dangChay.value = false
        TrangThai.tinhHinh.value = null
        // Chào tạm biệt rồi mới tắt giọng (đợi 3 giây cho nói xong).
        val g = giong; giong = null
        if (g != null) {
            if (daChao) g.noi(cauNoi.ketThuc())
            android.os.Handler(Looper.getMainLooper()).postDelayed({ g.tat() }, 3000)
        }
        super.onDestroy()
    }

    companion object {
        const val KENH = "chuyen_di"
        /** Đồng hồ giờ Việt Nam, để biết biển cấm theo giờ (giờ cao điểm) có đang áp dụng. */
        private val GIO_VN: java.util.Calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Ho_Chi_Minh"))
        const val DUNG = "vn.muoi.troly.DUNG"
        /** "fused" = LocationManager.FUSED_PROVIDER (Android 12+), viết bằng chữ để chạy được cả máy cũ. */
        val NGUON = listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
    }
}
