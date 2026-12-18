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
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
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
    private var dongCo: DongCo? = null
    private var khoDangDung: KhoDuLieu? = null
    private val canhGps = CanhGps()
    private var lucBatDau = 0L
    private var lucTot: Long? = null              // lần cuối có vị trí GPS tốt
    private var lucThuTai = 0L
    private var daBaoThieu = false
    /** Điện thoại tự tắt Muối giữa chuyến và không cho chạy lại: phải nói cho anh biết. */
    private var biTat = false
    /** Android vừa tắt Muối rồi tự mở lại: có thể không còn quyền đọc GPS khi app không ở trên màn hình. */
    private var tuMoLai = false
    private var loiTinh = 0                        // số lần bộ tính lỗi liên tiếp
    private var khoaCpu: PowerManager.WakeLock? = null
    private val dongHo = Handler(Looper.getMainLooper())
    private val nhip = object : Runnable {
        override fun run() { try { kiemTra() } catch (e: Exception) { }; dongHo.postDelayed(this, 2000) }
    }
    private var daChao = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val cd = getSharedPreferences("cai_dat", 0)
        cauNoi.cheDo = try { CheDo.valueOf(cd.getString("che_do", CheDo.THUONG.name)!!) } catch (e: Exception) { CheDo.THUONG }
        cauNoi.coKhach = cd.getBoolean("co_khach", false)
        giong = Giong(this) { loi ->
            TrangThai.loiGiong.value = loi
            if (loi == null && !daChao) {
                daChao = true
                noiThuong(if (biTat) "Điện thoại vừa tắt Muối. Em không cảnh báo được nữa, khi dừng xe anh mở lại app giúp em."
                    else if (tuMoLai) "Điện thoại vừa tắt Muối, em đã chạy lại. Khi dừng xe anh mở app Muối lên giúp em." else cauNoi.chao(), 60_000)
            }
        }
        DuLieuChung.napNeuCan(this)
    }

    private fun noiThuong(chu: String, hanMs: Long) {
        giong?.noi(CauCho(chu, 1, SystemClock.elapsedRealtime() + hanMs))
    }

    /** Lấy bộ tính theo kho dữ liệu mới nhất (dữ liệu có thể nạp xong sau khi đã bắt đầu đi). */
    private fun layDongCo(): DongCo? {
        val k = DuLieuChung.kho ?: return dongCo
        if (k.cameras.isEmpty() && k.doan.isEmpty()) return dongCo
        // Đang đi mà có dữ liệu mới: chuyến sau mới dùng, để không quên camera đang theo dõi. Trừ khi bộ đang dùng còn thiếu.
        val cu = khoDangDung
        if (cu == null || (k !== cu && (cu.cameras.isEmpty() || cu.doan.isEmpty()))) { khoDangDung = k; dongCo = DongCo(k) }
        return dongCo
    }

    /** Mỗi 2 giây: mất GPS, thiếu dữ liệu, âm lượng tắt thì báo. Muối không được im lặng mà không nói lý do. */
    private fun kiemTra() {
        val now = SystemClock.elapsedRealtime()
        giong?.kiemTra()
        canhGps.kiemTra(now, lucBatDau, lucTot)?.let { noiThuong(it, 20_000) }
        if (now - (lucTot ?: now) > 6000) TrangThai.tinhHinh.value = null      // không để thông tin cũ trên màn hình
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        TrangThai.amLuongTat.value = am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        if (layDongCo() == null) {
            if (now - lucBatDau > 20_000 && !daBaoThieu) {
                daBaoThieu = true
                noiThuong("Em chưa có dữ liệu camera và tốc độ nên chưa cảnh báo được. Em đang tải, cần có mạng.", 60_000)
            }
            if (now - lucThuTai > 60_000) { lucThuTai = now; DuLieuChung.napNeuCan(this, batBuocKiemTra = true) }
        } else if (daBaoThieu) { daBaoThieu = false; noiThuong("Đã có dữ liệu, em bắt đầu cảnh báo.", 60_000) }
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
            biTat = intent == null            // Android tự khởi động lại sau khi tắt Muối giữa chuyến
            TrangThai.loi.value = "Android không cho chạy theo dõi chuyến đi. Anh mở app và bấm Bắt đầu lại."
            dungHan()
            return START_NOT_STICKY
        }
        if (!dangNghe) { tuMoLai = intent == null; batDauNgheGps() }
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
            lucBatDau = SystemClock.elapsedRealtime(); lucThuTai = lucBatDau
            LoTrinh.batDauChuyen()
            khoaCpu = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "muoi:chuyen_di").apply { setReferenceCounted(false); acquire(12 * 3600_000L) }
            dongHo.postDelayed(nhip, 2000)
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
        if (viTri.hasSpeed() && viTri.hasAccuracy() && viTri.accuracy <= 60) lucTot = viTri.elapsedRealtimeNanos / 1_000_000
        canhBao(viTri)
        try { LoTrinh.khiCoViTri(viTri)?.let { noiThuong(it, 60_000) } } catch (e: Exception) { }
    }

    /** Đưa vị trí vào bộ tính; điều gì cần nói thì đọc lên. */
    private fun canhBao(l: Location) {
        val dc = layDongCo() ?: return
        val d = Diem(
            lat = l.latitude, lon = l.longitude,
            tocDoKmh = if (l.hasSpeed()) l.speed * 3.6 else null,
            huong = if (l.hasBearing() && l.hasSpeed() && l.speed > 1.5f) l.bearing.toDouble() else null,
            lucMs = l.elapsedRealtimeNanos / 1_000_000,
            saiSoM = if (l.hasAccuracy()) l.accuracy.toDouble() else 50.0,
            thu = GIO_VN.run { timeInMillis = System.currentTimeMillis(); (get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7 },
            phut = GIO_VN.run { get(java.util.Calendar.HOUR_OF_DAY) * 60 + get(java.util.Calendar.MINUTE) },
        )
        val suKien = try { dc.xuLy(d).also { loiTinh = 0 } } catch (e: Exception) {
            dongCo = khoDangDung?.let { DongCo(it) }
            if (++loiTinh == 5) noiThuong("Em đang bị lỗi, tạm thời không cảnh báo được. Anh tự để ý biển báo và camera.", 60_000)
            emptyList()
        }
        TrangThai.tinhHinh.value = dc.tinhHinh
        val now = SystemClock.elapsedRealtime()
        for (c in suKien.map { cauNoi.cho(it, now) }.sortedByDescending { it.uuTien }) giong?.noi(c)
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
        dongHo.removeCallbacks(nhip)
        try { khoaCpu?.release() } catch (e: Exception) { }
        TrangThai.amLuongTat.value = false
        TrangThai.dangChay.value = false
        TrangThai.tinhHinh.value = null
        // Chào tạm biệt rồi mới tắt giọng (đợi 3 giây cho nói xong).
        val g = giong
        if (g != null) {
            if (biTat) Handler(Looper.getMainLooper()).postDelayed({ giong = null; g.tat() }, 15_000)   // chờ nói xong câu báo bị tắt
            else {
                giong = null
                if (daChao) g.noiCuoi(cauNoi.ketThuc())
                Handler(Looper.getMainLooper()).postDelayed({ g.tat() }, 3500)
            }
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
