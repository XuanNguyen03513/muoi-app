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

    override fun onBind(intent: Intent?): IBinder? = null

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
        super.onDestroy()
    }

    companion object {
        const val KENH = "chuyen_di"
        const val DUNG = "vn.muoi.troly.DUNG"
        /** "fused" = LocationManager.FUSED_PROVIDER (Android 12+), viết bằng chữ để chạy được cả máy cũ. */
        val NGUON = listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
    }
}
