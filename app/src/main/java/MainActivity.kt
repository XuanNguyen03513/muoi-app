package vn.muoi.troly

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import java.util.Locale
import kotlin.math.roundToInt

/** Chữ trên màn hình khởi động. Đổi khi chủ dự án cho biết tên cần ghi. */
const val SAN_PHAM_CUA = "Sản phẩm của bố ku Hải"

/** Quá số giây này không có tín hiệu GPS mới thì báo mất GPS (ví dụ khi vào hầm). */
const val GPS_CU_GIAY = 5

private val XanhDam = Color(0xFF0E1A2B)
private val Vang = Color(0xFFF2B33D)
private val Do = Color(0xFFB3261E)
private val XamNhat = Color(0xFFB0BEC5)

private const val LOI_QUYEN = "Muối cần quyền Vị trí CHÍNH XÁC để cảnh báo camera. " +
    "Anh bấm nút dưới, vào Quyền → Vị trí → chọn \"Chỉ cho phép khi dùng ứng dụng\" và bật \"Dùng vị trí chính xác\"."

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()   // Android 15 bắt buộc vẽ tràn viền; ta tự chừa chỗ cho thanh điều hướng.
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MaterialTheme { ManHinh() } }
    }
}

@Composable
fun ManHinh() {
    var daChao by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!daChao) delay(2000)
        daChao = true
    }
    if (daChao) ManHinhChinh() else ManHinhChao()
}

@Composable
fun ManHinhChao() {
    Column(
        Modifier.fillMaxSize().background(XanhDam),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Muối", color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Bold)
        Text("trợ lý lái xe", color = Vang, fontSize = 20.sp)
        Text(SAN_PHAM_CUA, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(top = 48.dp))
    }
}

private fun coQuyenViTri(ngu: Context) =
    ContextCompat.checkSelfPermission(ngu, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(ngu, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Chỉ được cấp vị trí gần đúng: không có tốc độ, sai số vài km, Muối không cảnh báo được. */
private fun chiViTriGanDung(ngu: Context) = coQuyenViTri(ngu) &&
    ContextCompat.checkSelfPermission(ngu, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED

private fun biTietKiemPin(ngu: Context) =
    !(ngu.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ngu.packageName)

private fun gpsDangBat(ngu: Context) =
    (ngu.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        .isProviderEnabled(LocationManager.GPS_PROVIDER)

private fun batDauChuyenDi(ngu: Context) =
    ContextCompat.startForegroundService(ngu, Intent(ngu, ChuyenDiService::class.java))

private fun quyenCanXin(): Array<String> {
    val q = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) q += Manifest.permission.POST_NOTIFICATIONS
    return q.toTypedArray()
}

/**
 * Khi chưa bắt đầu chuyến đi, màn hình tự lấy vị trí (Wi-Fi/mạng trước, GPS sau)
 * để chấm xe lên bản đồ và lập tuyến được ngay, không phải chờ vệ tinh.
 */
@SuppressLint("MissingPermission")
@Composable
private fun NgheViTriKhiChuaDi(bat: Boolean) {
    val ngu = LocalContext.current
    DisposableEffect(bat) {
        val lm = ngu.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var lucCoGps = 0L
        val nghe = object : LocationListener {
            override fun onLocationChanged(l: Location) {
                val laGps = l.provider == LocationManager.GPS_PROVIDER
                if (laGps) lucCoGps = l.elapsedRealtimeNanos
                if (!laGps && lucCoGps != 0L && l.elapsedRealtimeNanos - lucCoGps < 5_000_000_000L) return
                TrangThai.viTri.value = l
                LoTrinh.khiCoViTri(l)
            }
            override fun onProviderDisabled(provider: String) {}
            override fun onProviderEnabled(provider: String) {}
        }
        if (bat) try {
            val nguon = ChuyenDiService.NGUON.filter { lm.allProviders.contains(it) }
            val cu = nguon.mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (cu != null && TrangThai.viTri.value == null) TrangThai.viTri.value = cu
            for (n in nguon) lm.requestLocationUpdates(n, 2000L, 0f, nghe, Looper.getMainLooper())
        } catch (e: Exception) { }
        onDispose { try { lm.removeUpdates(nghe) } catch (e: Exception) { } }
    }
}

@Composable
fun ManHinhChinh() {
    val ngu = LocalContext.current
    val viTri by TrangThai.viTri.collectAsState()
    val dangChay by TrangThai.dangChay.collectAsState()
    val loiDichVu by TrangThai.loi.collectAsState()
    val loiGiong by TrangThai.loiGiong.collectAsState()
    val amLuongTat by TrangThai.amLuongTat.collectAsState()
    val tinhHinh by TrangThai.tinhHinh.collectAsState()
    val moTaDuLieu by TrangThai.moTaDuLieu.collectAsState()
    val cameras by TrangThai.cameras.collectAsState()
    val diemDen by TrangThai.diemDen.collectAsState()
    val cacTuyen by TrangThai.cacTuyen.collectAsState()
    val tuyenChon by TrangThai.tuyenChon.collectAsState()
    val dangTinhTuyen by TrangThai.dangTinhTuyen.collectAsState()
    val loiTuyen by TrangThai.loiTuyen.collectAsState()
    val diemDung by TrangThai.diemDung.collectAsState()
    LaunchedEffect(Unit) { DuLieuChung.napNeuCan(ngu) }
    var canhBao by remember { mutableStateOf<String?>(null) }
    var canMoCaiDatApp by remember { mutableStateOf(false) }
    var coQuyen by remember { mutableStateOf(coQuyenViTri(ngu)) }
    /** Sau khi được cấp quyền thì mở luôn Google Maps (khi anh bấm "Đi – dẫn đường bằng Google Maps"). */
    var moMapsSau by remember { mutableStateOf(false) }
    /** Địa chỉ cần mở trong Google Maps sau khi được cấp quyền (nút "Tìm bằng Google Maps"). */
    var timMapsSau by remember { mutableStateOf<String?>(null) }
    var choBatDau by remember { mutableStateOf(false) }

    // Đồng hồ mỗi giây: để biết GPS có bị mất không và GPS của máy có đang bật không.
    var bayGio by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var ganDung by remember { mutableStateOf(chiViTriGanDung(ngu)) }
    var tietKiemPin by remember { mutableStateOf(biTietKiemPin(ngu)) }
    var gpsBat by remember { mutableStateOf(gpsDangBat(ngu)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            bayGio = SystemClock.elapsedRealtimeNanos()
            gpsBat = gpsDangBat(ngu)
            ganDung = chiViTriGanDung(ngu)
            // Anh vừa cấp quyền trong Cài đặt rồi quay lại: bỏ dòng báo đỏ và lấy vị trí ngay.
            if (!coQuyen && coQuyenViTri(ngu)) {
                coQuyen = true; canMoCaiDatApp = false
                if (canhBao == LOI_QUYEN) canhBao = null
            }
            tietKiemPin = biTietKiemPin(ngu)
        }
    }

    fun moMaps() {
        val d = TrangThai.diemDen.value ?: return
        if (!LoTrinh.moGoogleMaps(ngu, d)) canhBao = "Không mở được Google Maps trên máy này."
    }

    // Xin quyền ngay khi mở app, để biết vị trí và lập tuyến được luôn.
    val xinQuyen = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        coQuyen = coQuyenViTri(ngu)
        canhBao = if (coQuyen) null else LOI_QUYEN
        canMoCaiDatApp = !coQuyen
    }
    // Xin quyền khi bấm Đi / Bắt đầu, được cấp thì đi luôn.
    val xinQuyenRoiDi = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        coQuyen = coQuyenViTri(ngu)
        if (coQuyen) {
            canhBao = null; canMoCaiDatApp = false
            batDauChuyenDi(ngu)
            if (moMapsSau) moMaps()
            timMapsSau?.let { LoTrinh.timTrongGoogleMaps(ngu, it) }
        } else {
            canhBao = LOI_QUYEN; canMoCaiDatApp = true
        }
        moMapsSau = false
        timMapsSau = null
        choBatDau = false
    }
    LaunchedEffect(Unit) { if (!coQuyenViTri(ngu)) xinQuyen.launch(quyenCanXin()) }

    /** Bắt đầu chuyến đi (dịch vụ chạy nền), xin quyền nếu còn thiếu. */
    fun batDau(voiMaps: Boolean, timMaps: String? = null) {
        val thieuThongBao = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ngu, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (coQuyenViTri(ngu) && !thieuThongBao) {
            if (!TrangThai.dangChay.value) batDauChuyenDi(ngu)
            if (voiMaps) moMaps()
            if (timMaps != null && !LoTrinh.timTrongGoogleMaps(ngu, timMaps)) canhBao = "Không mở được Google Maps trên máy này."
        } else if (!choBatDau) {
            choBatDau = true
            moMapsSau = voiMaps
            timMapsSau = timMaps
            xinQuyenRoiDi.launch(quyenCanXin())
        }
    }

    NgheViTriKhiChuaDi(bat = coQuyen && !dangChay)

    Box(Modifier.fillMaxSize()) {
        // Trạm hiện trên bản đồ: có tuyến thì trạm dọc tuyến; chưa có tuyến thì trạm quanh xe (khoảng 2–3 km).
        val oXe = viTri?.let { Math.floor(it.latitude * 100).toLong() * 100000 + Math.floor(it.longitude * 100).toLong() }
        val tuyenDangChon = cacTuyen.getOrNull(tuyenChon)
        val tramHien = remember(tuyenDangChon, oXe, cameras) {
            tuyenDangChon?.trams?.map { it.tram }
                ?: viTri?.let { l -> DuLieuChung.kho?.tramGan(l.latitude, l.longitude) }.orEmpty()
        }
        BanDo(
            viTri, cameras, Modifier.fillMaxSize(),
            cacTuyen = cacTuyen, tuyenChon = tuyenChon, diemDen = diemDen, diemDung = diemDung, trams = tramHien,
            theoXe = dangChay || diemDen == null,
            khiNhanGiu = { la, lo ->
                val d = DiaDiem("Điểm chọn trên bản đồ", String.format(Locale.US, "%.5f, %.5f", la, lo), la, lo)
                if (TrangThai.dangThemDiemDung.value) LoTrinh.themDiemDung(d.copy(ten = "Điểm dừng chọn trên bản đồ"))
                else if (!TrangThai.dangChay.value) LoTrinh.chonDiemDen(d)
            },
        )

        // Phía trên: thông báo lỗi (nếu có) và ô tìm điểm đến.
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            val loi = when {
                !gpsBat -> "GPS (Vị trí) của điện thoại đang TẮT. Anh bấm để bật."
                ganDung -> LOI_QUYEN
                canhBao != null -> canhBao
                loiDichVu != null -> loiDichVu
                loiGiong != null -> loiGiong
                amLuongTat -> "Âm lượng phương tiện đang TẮT, anh sẽ không nghe được Muối. Anh tăng âm lượng lên."
                else -> null
            }
            if (loi != null) {
                Column(
                    Modifier.fillMaxWidth().background(Do).statusBarsPadding().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(loi, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
                    if (!gpsBat) {
                        TextButton(onClick = { ngu.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
                            Text("Mở cài đặt Vị trí", color = Vang, fontSize = 17.sp)
                        }
                    } else if (loiGiong != null && !ganDung && canhBao == null && loiDichVu == null) {
                        TextButton(onClick = {
                            try { ngu.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                            catch (e: Exception) { ngu.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                        }) { Text("Mở cài đặt giọng đọc", color = Vang, fontSize = 17.sp) }
                    } else if (canMoCaiDatApp || ganDung) {
                        TextButton(onClick = {
                            ngu.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ngu.packageName))
                            )
                        }) { Text("Mở cài đặt quyền của Muối", color = Vang, fontSize = 17.sp) }
                    }
                }
            }
            if (!dangChay) {
                O_TimDiemDen(if (loi == null) Modifier.statusBarsPadding() else Modifier,
                    timBangMaps = { batDau(voiMaps = false, timMaps = it) })
            }
        }

        // Phía dưới: bảng lập lộ trình (khi chưa đi) hoặc bảng tốc độ (khi đang đi).
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(XanhDam.copy(alpha = 0.94f))
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val den = diemDen
            if (!dangChay && den != null) {
                BangLoTrinh(den, diemDung, cacTuyen, tuyenChon, dangTinhTuyen, loiTuyen,
                    diMaps = { batDau(voiMaps = true) },
                    diMuoi = { batDau(voiMaps = false) },
                )
            } else {
                BangChuyenDi(
                    dangChay, viTri, bayGio, tinhHinh, den, cacTuyen.getOrNull(tuyenChon),
                    batDau = { batDau(voiMaps = false) },
                    moMaps = { moMaps() },
                )
            }
            if (!dangChay && tietKiemPin) TextButton(onClick = {
                try { ngu.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ngu.packageName))) }
                catch (e: Exception) { ngu.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }) { Text("⚠ Bấm để điện thoại không tự tắt Muối giữa đường", color = Vang, fontSize = 15.sp) }
            Text(moTaDuLieu, color = Color(0xFF90A4AE), fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Ô "Đi đến đâu?": gõ tên, chọn từ danh sách gợi ý; ô trống thì hiện các điểm đến gần đây. */
@Composable
private fun O_TimDiemDen(modifier: Modifier, timBangMaps: (String) -> Unit) {
    val ngu = LocalContext.current
    val tieuDiem = LocalFocusManager.current
    var chu by rememberSaveable { mutableStateOf("") }
    var moDanhSach by remember { mutableStateOf(false) }
    var ketQua by remember { mutableStateOf<List<DiaDiem>>(emptyList()) }
    var dangTim by remember { mutableStateOf(false) }
    var loiTim by remember { mutableStateOf<String?>(null) }
    var lanTim by remember { mutableIntStateOf(0) }
    var chinhXac by remember { mutableStateOf<List<DiaDiem>>(emptyList()) }
    var dangTimChinhXac by remember { mutableStateOf(false) }
    var loiChinhXac by remember { mutableStateOf<String?>(null) }

    // Gợi ý khi đang gõ (Photon): gõ xong 0,7 giây mới tìm, để không gửi quá nhiều yêu cầu lên máy chủ miễn phí.
    LaunchedEffect(chu) {
        chinhXac = emptyList(); loiChinhXac = null
        if (!moDanhSach || chu.trim().length < 3) { ketQua = emptyList(); loiTim = null; return@LaunchedEffect }
        val dayDu = TimDuong.laDiaChiDayDu(chu)
        delay(if (dayDu) 1200 else 700)
        dangTim = true
        val vt = TrangThai.viTri.value
        try {
            val ds = withContext(Dispatchers.IO) { TimDuong.timDiaDiem(chu, vt?.latitude, vt?.longitude) }
            // Địa chỉ đầy đủ: bỏ các gợi ý không có tên đường đã gõ, rồi tự tìm đúng địa chỉ luôn.
            ketQua = if (dayDu) {
                val duong = TimDuong.cachThuPhoton(chu).second
                if (duong.isEmpty()) ds else TimDuong.locTheoDuong(ds, duong, chu)
            } else ds
            loiTim = null
            if (dayDu) lanTim++

        } catch (e: Exception) {
            ketQua = emptyList()
            loiTim = "Chưa tìm được (cần có mạng)."
        } finally {
            dangTim = false
        }
    }

    // Tìm đúng địa chỉ đầy đủ (Nominatim): chỉ khi bấm nút Tìm, theo quy định của máy chủ miễn phí.
    LaunchedEffect(lanTim) {
        if (lanTim == 0 || chu.trim().length < 3) return@LaunchedEffect
        dangTimChinhXac = true
        loiChinhXac = null
        val vt = TrangThai.viTri.value
        try {
            chinhXac = withContext(Dispatchers.IO) { TimDuong.timChinhXac(chu, vt?.latitude, vt?.longitude) }
            if (chinhXac.isEmpty()) loiChinhXac = "Bản đồ chưa có địa chỉ này. Anh thử gõ tên đường và phường/xã, " +
                "hoặc nhấn giữ đúng chỗ trên bản đồ."
        } catch (e: Exception) {
            chinhXac = emptyList()
            loiChinhXac = "Chưa tìm được (cần có mạng)."
        } finally {
            dangTimChinhXac = false
        }
    }

    val themDung by TrangThai.dangThemDiemDung.collectAsState()
    val oNhap = remember { FocusRequester() }
    // Bấm "＋ Thêm điểm dừng": xóa ô, mở bàn phím để gõ điểm dừng.
    LaunchedEffect(themDung) {
        if (themDung) { chu = ""; moDanhSach = true; try { oNhap.requestFocus() } catch (e: Exception) {} }
        else TrangThai.diemDen.value?.let { if (chu.isEmpty()) chu = it.ten }
    }

    fun chon(d: DiaDiem) {
        moDanhSach = false
        ketQua = emptyList()
        tieuDiem.clearFocus()
        LoTrinh.luuGanDay(ngu, d)
        if (TrangThai.dangThemDiemDung.value) {
            chu = TrangThai.diemDen.value?.ten ?: ""
            LoTrinh.themDiemDung(d)
        } else {
            chu = d.ten
            LoTrinh.chonDiemDen(d)
        }
    }

    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        TextField(
            value = chu,
            onValueChange = { chu = it; moDanhSach = true },
            placeholder = { Text(if (themDung) "Thêm điểm dừng ở đâu?" else "Đi đến đâu?", fontSize = 18.sp) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
            trailingIcon = {
                if (themDung) TextButton(onClick = {
                    TrangThai.dangThemDiemDung.value = false
                    tieuDiem.clearFocus(); ketQua = emptyList(); loiTim = null
                }) { Text("Thôi", fontSize = 16.sp, color = Color.DarkGray) }
                else if (chu.isNotEmpty()) TextButton(onClick = {
                    chu = ""; ketQua = emptyList(); loiTim = null
                    LoTrinh.huy()
                }) { Text("✕", fontSize = 20.sp, color = Color.DarkGray) }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { moDanhSach = true; lanTim++ }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().focusRequester(oNhap).onFocusChanged { moDanhSach = it.isFocused },
        )
        val hayDi = remember(moDanhSach, chu) { if (moDanhSach && chu.isEmpty()) LoTrinh.hayDi(ngu) else emptyList() }
        val ganDay = remember(moDanhSach, chu) {
            if (moDanhSach && chu.isEmpty()) LoTrinh.ganDay(ngu).filterNot { g ->
                hayDi.any { HinhHoc.khoangCach(it.lat, it.lon, g.lat, g.lon) < 30 }
            } else emptyList()
        }
        val hien = chinhXac + (if (ketQua.isNotEmpty()) ketQua else hayDi + ganDay)
        val coChu = chu.trim().length >= 3
        if (moDanhSach && (hien.isNotEmpty() || coChu || dangTim || loiTim != null)) {
            Column(
                Modifier.padding(top = 4.dp).fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(14.dp))
                    .heightIn(max = 330.dp).verticalScroll(rememberScrollState())
            ) {
                if (coChu) {
                    Text(
                        "🗺 Tìm bằng Google Maps (Muối vẫn cảnh báo camera)",
                        color = Color(0xFF2E7D32), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable {
                            tieuDiem.clearFocus(); moDanhSach = false
                            timBangMaps(chu.trim())
                        }.padding(14.dp),
                    )
                }
                if (coChu && chinhXac.isEmpty()) {
                    Text(
                        if (dangTimChinhXac) "Đang tìm đúng địa chỉ…" else "🔍 Tìm đúng địa chỉ này (hoặc bấm nút Tìm trên bàn phím)",
                        color = Color(0xFF1565C0), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable { if (!dangTimChinhXac) lanTim++ }.padding(14.dp),
                    )
                }
                val lcx = loiChinhXac
                if (lcx != null && !dangTimChinhXac) Text(lcx, color = Do, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 14.dp))
                if (chinhXac.isNotEmpty()) {
                    Text("Đúng địa chỉ", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp, top = 8.dp))
                }
                if (ketQua.isEmpty() && hayDi.isNotEmpty() && chinhXac.isEmpty()) {
                    Text("⭐ Hay đi", color = Color(0xFFB8860B), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 14.dp, top = 8.dp))
                }
                if (dangTim) Text("Đang tìm…", color = Color.Gray, fontSize = 15.sp, modifier = Modifier.padding(14.dp))
                val lt = loiTim
                if (lt != null && !dangTim) Text(lt, color = Do, fontSize = 15.sp, modifier = Modifier.padding(14.dp))
                for ((i, d) in hien.withIndex()) {
                    if (i == chinhXac.size && i > 0 && ketQua.isNotEmpty()) {
                        Text("Gợi ý khác", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp, top = 8.dp))
                    }
                    if (ketQua.isEmpty() && i == chinhXac.size + hayDi.size && ganDay.isNotEmpty()) {
                        Text("Gần đây", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(start = 14.dp, top = 8.dp))
                    }
                    Column(Modifier.fillMaxWidth().clickable { chon(d) }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(d.ten, color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (d.diaChi.isNotEmpty()) Text(d.diaChi, color = Color.DarkGray, fontSize = 14.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Bảng lập lộ trình: các tuyến để chọn, camera trên tuyến, nút Đi. */
@Composable
private fun BangLoTrinh(
    den: DiaDiem,
    diemDung: List<DiaDiem>,
    cacTuyen: List<Tuyen>,
    tuyenChon: Int,
    dangTinh: Boolean,
    loi: String?,
    diMaps: () -> Unit,
    diMuoi: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Đến: " + den.ten, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        TextButton(onClick = { LoTrinh.huy() }) { Text("Hủy", color = XamNhat, fontSize = 16.sp) }
    }
    // Các điểm dừng: ↑ đưa lên trước, ✕ bỏ.
    diemDung.forEachIndexed { i, d ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Dừng ${i + 1}: " + d.ten, color = Color(0xFFFFB74D), fontSize = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (i > 0) TextButton(onClick = { LoTrinh.lenDiemDung(i) }) { Text("↑", color = Color.White, fontSize = 18.sp) }
            TextButton(onClick = { LoTrinh.xoaDiemDung(i) }) { Text("✕", color = XamNhat, fontSize = 16.sp) }
        }
    }
    val ngu = LocalContext.current
    var daLuu by remember(den) { mutableStateOf(LoTrinh.laHayDi(ngu, den)) }
    var hoiTen by remember { mutableStateOf(false) }
    val themDung by TrangThai.dangThemDiemDung.collectAsState()
    if (themDung) {
        Text("Gõ tên điểm dừng ở ô phía trên, hoặc nhấn giữ đúng chỗ trên bản đồ.", color = Vang, fontSize = 15.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (diemDung.size < LoTrinh.TOI_DA_DIEM_DUNG) {
            TextButton(onClick = { TrangThai.dangThemDiemDung.value = true }) {
                Text("＋ Thêm điểm dừng", color = Color(0xFFFFB74D), fontSize = 16.sp)
            }
        } else Spacer(Modifier.width(1.dp))
        TextButton(onClick = { if (daLuu) { LoTrinh.boHayDi(ngu, den); daLuu = false } else hoiTen = true }) {
            Text(if (daLuu) "⭐ Đã lưu (bấm để bỏ)" else "☆ Lưu điểm này", color = Vang, fontSize = 16.sp)
        }
    }
    if (hoiTen) {
        var ten by remember { mutableStateOf(if (den.ten.startsWith("Điểm chọn")) "" else den.ten) }
        AlertDialog(
            onDismissRequest = { hoiTen = false },
            title = { Text("Lưu vào ⭐ Hay đi") },
            text = {
                Column {
                    Text("Đặt tên ngắn cho dễ chọn, ví dụ: Nhà, Cơ quan, Nhà bà.", fontSize = 15.sp)
                    TextField(value = ten, onValueChange = { ten = it }, singleLine = true,
                        placeholder = { Text("Tên điểm") }, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { LoTrinh.luuHayDi(ngu, den, ten); daLuu = true; hoiTen = false }) { Text("Lưu", fontSize = 17.sp) }
            },
            dismissButton = { TextButton(onClick = { hoiTen = false }) { Text("Thôi", fontSize = 17.sp) } },
        )
    }
    if (dangTinh) Text("Đang tính đường…", color = Vang, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
    if (loi != null && !dangTinh) {
        Text(loi, color = Vang, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (cacTuyen.isEmpty() && TrangThai.viTri.value != null) {
            TextButton(onClick = { LoTrinh.tinhLai() }) { Text("Thử lại", color = Vang, fontSize = 17.sp) }
        }
    }
    if (cacTuyen.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().heightIn(max = 250.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            cacTuyen.forEachIndexed { i, t ->
                val chon = i == tuyenChon
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .background(if (chon) Color(0xFF1565C0) else Color(0xFF22324A), RoundedCornerShape(12.dp))
                        .clickable { TrangThai.tuyenChon.value = i }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        "Tuyến ${i + 1} · ${chuKm(t.quangDuongM)} · ${chuPhut(t.thoiGianS)} · " +
                            if (t.cameras.isEmpty()) "không có camera" else "${t.cameras.size} camera",
                        color = Color.White, fontSize = 17.sp, fontWeight = if (chon) FontWeight.Bold else FontWeight.Normal,
                    )
                    if (t.qua.isNotEmpty()) Text("qua " + t.qua, color = XamNhat, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (chon) for (c in t.cameras.take(4)) Text(
                        "• km ${chuKmNgan(c.cachDauM)}: " + tenCamera(c.camera.loai) +
                            (if (c.camera.moTa.isNotEmpty()) " – " + c.camera.moTa else "") +
                            (if (c.camera.tinCay == "thap") " (chưa chắc)" else ""),
                        color = Vang, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (chon && t.cameras.size > 4) Text("… và ${t.cameras.size - 4} camera nữa", color = Vang, fontSize = 14.sp)
                    if (chon) {
                        val xang = t.trams.filter { it.tram.loai == "xang" }
                        val soPlx = xang.count { it.tram.laPetrolimex }
                        val soSac = t.trams.count { it.tram.loai == "sac" }
                        val dn = t.trams.filter { it.tram.loai == "dung_nghi" }
                        Text(
                            "⛽ ${xang.size} cây xăng ($soPlx Petrolimex) · 🔌 $soSac trạm sạc" +
                                (if (dn.isNotEmpty()) " · ${dn.size} trạm dừng nghỉ" else ""),
                            color = Color(0xFF90CAF9), fontSize = 14.sp,
                        )
                        // Petrolimex dọc tuyến, để anh định chỗ đổ xăng.
                        val dsPlx = xang.filter { it.tram.laPetrolimex }
                        if (dsPlx.isNotEmpty()) Text(
                            "Petrolimex ở km " + dsPlx.take(8).joinToString(", ") { chuKmNgan(it.cachDauM) } +
                                (if (dsPlx.size > 8) "…" else ""),
                            color = Color(0xFF90CAF9), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        for (dc in t.doanCamOTo.filter { it.gio != null }.take(3)) Text(
                            "⚠ Qua đường cấm ô tô theo giờ" +
                                (if (dc.ten.isNotEmpty()) ": " + dc.ten else "") + MoTaGio.ngan(dc.gio),
                            color = Color(0xFFFF8A65), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Text("Thời gian tính khi đường thông thoáng, chưa tính tắc đường." +
            (if (diemDung.isNotEmpty()) " Có điểm dừng nên chỉ có một tuyến." else ""), color = Color(0xFF90A4AE), fontSize = 12.sp)
        Button(
            onClick = diMaps,
            colors = ButtonDefaults.buttonColors(containerColor = Vang),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(60.dp),
        ) { Text("Đi – dẫn đường bằng Google Maps", fontSize = 19.sp, color = XanhDam) }
        OutlinedButton(
            onClick = diMuoi,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp),
        ) { Text("Đi theo tuyến này cùng Muối", fontSize = 17.sp, color = Color.White) }
    }
}

/** Bảng khi đang đi (hoặc chưa có điểm đến): camera sắp tới, biển tốc độ, tốc độ xe, nút bắt đầu/kết thúc. */
@Composable
private fun BangChuyenDi(
    dangChay: Boolean,
    viTri: Location?,
    bayGio: Long,
    tinhHinh: TinhHinh?,
    den: DiaDiem?,
    tuyen: Tuyen?,
    batDau: () -> Unit,
    moMaps: () -> Unit,
) {
    val ngu = LocalContext.current
    val tuoiGiay = viTri?.let { (bayGio - it.elapsedRealtimeNanos) / 1_000_000_000L }
    val gpsMoi = tuoiGiay != null && tuoiGiay <= GPS_CU_GIAY
    val tocDo = viTri?.takeIf { gpsMoi && it.hasSpeed() }?.let { (it.speed * 3.6f).roundToInt() }
    val th = tinhHinh
    val cam = th?.cameraToi
    val camM = th?.khoangCachCameraM
    if (dangChay && den != null) {
        val l = viTri
        val conLai = if (tuyen != null && l != null) {
            val daDi = TimDuong.viTriTrenTuyen(tuyen, l.latitude, l.longitude).second
            val soCam = tuyen.cameras.count { it.cachDauM > daDi + 20 }
            "còn ${chuKm(maxOf(0.0, TimDuong.chieuDai(tuyen) - daDi))} · $soCam camera phía trước trên tuyến"
        } else null
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Đến: " + den.ten, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (conLai != null) Text(conLai, color = XamNhat, fontSize = 14.sp)
            }
            TextButton(onClick = moMaps) { Text("Google Maps", color = Vang, fontSize = 15.sp) }
        }
    }
    if (dangChay && cam != null && camM != null) {
        Text(
            tenCamera(cam.loai) + " · " + camM + " m" + (if (cam.tinCay == "thap") " (chưa chắc)" else ""),
            color = Vang, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        )
        if (cam.moTa.isNotEmpty()) Text(cam.moTa, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
    }
    if (dangChay && tuyen != null && viTri != null && tuyen.trams.isNotEmpty()) {
        val daDi = TimDuong.viTriTrenTuyen(tuyen, viTri.latitude, viTri.longitude).second
        val truoc = tuyen.trams.filter { it.cachDauM > daDi + 50 }
        val xang = truoc.firstOrNull { it.tram.loai == "xang" }
        val plx = truoc.firstOrNull { it.tram.loai == "xang" && it.tram.laPetrolimex }
        val sac = truoc.firstOrNull { it.tram.loai == "sac" }
        val dong = buildList {
            if (xang != null) add("⛽ " + xang.tram.tenNgan() + " " + chuKm(xang.cachDauM - daDi))
            if (plx != null && plx !== xang) add("Petrolimex " + chuKm(plx.cachDauM - daDi))
            if (sac != null) add("🔌 " + chuKm(sac.cachDauM - daDi))
        }
        if (dong.isNotEmpty()) Text(dong.joinToString(" · "), color = Color(0xFF90CAF9), fontSize = 16.sp,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    val tcChu = th?.tuyenCam
    if (dangChay && tcChu != null && cam == null) {
        Text("📷 " + tcChu, color = Vang, fontSize = 17.sp, textAlign = TextAlign.Center)
    }
    val dcChu = th?.doanCam
    if (dangChay && dcChu != null) {
        Text("⛔ " + dcChu, color = Color(0xFFFF5252), fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
    val ngaTu = th?.ngaTu
    if (dangChay && ngaTu != null) {
        Text(ngaTu, color = Color(0xFFFF8A65), fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val gioiHan = th?.gioiHan
        if (dangChay && gioiHan != null) {
            BienToc(gioiHan, th?.laUocTinh == true)
            Spacer(Modifier.width(16.dp))
        }
        Text(
            when {
                !dangChay -> "Chưa bắt đầu"
                tocDo != null -> "$tocDo km/h"
                gpsMoi -> "Đang bắt vệ tinh…"
                viTri != null && !gpsMoi && tuoiGiay != null && tuoiGiay < 600 -> "Mất tín hiệu GPS"
                else -> "Đang tìm GPS…"
            },
            color = Color.White, fontSize = if (dangChay) 36.sp else 28.sp, fontWeight = FontWeight.Bold,
        )
    }
    if (gpsMoi) {
        val saiSo = viTri?.takeIf { it.hasAccuracy() }?.accuracy?.roundToInt()
        val tuVeTinh = viTri?.provider == LocationManager.GPS_PROVIDER || viTri?.hasSpeed() == true
        if (saiSo != null) Text(
            if (tuVeTinh) "GPS chính xác khoảng ±$saiSo m" else "Vị trí tạm theo Wi-Fi/mạng, sai số ±$saiSo m",
            color = XamNhat, fontSize = 14.sp,
        )
    }
    if (!dangChay) Text("Gõ điểm đến ở ô trên cùng, hoặc nhấn giữ một chỗ trên bản đồ.",
        color = XamNhat, fontSize = 14.sp, textAlign = TextAlign.Center)
    Button(
        onClick = {
            if (dangChay) ngu.stopService(Intent(ngu, ChuyenDiService::class.java)) else batDau()
        },
        colors = ButtonDefaults.buttonColors(containerColor = if (dangChay) Do else Vang),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(68.dp),
    ) {
        Text(
            if (dangChay) "Kết thúc chuyến đi" else "Bắt đầu chuyến đi (không cần điểm đến)",
            fontSize = if (dangChay) 24.sp else 18.sp, color = if (dangChay) Color.White else XanhDam,
            textAlign = TextAlign.Center,
        )
    }
}

fun tenCamera(loai: String) = when (loai) {
    "den_do" -> "Camera đèn đỏ"
    "toc_do" -> "Camera tốc độ"
    "di_dong" -> "Điểm bắn tốc độ"
    else -> "Camera phạt nguội"
}

/** Biển giới hạn tốc độ: viền đỏ, số đen. Viền xám và dấu "~" khi là mức ước tính theo luật chung. */
@Composable
fun BienToc(gioiHan: Int, laUocTinh: Boolean) {
    Box(
        Modifier.size(64.dp).background(Color.White, CircleShape)
            .border(7.dp, if (laUocTinh) Color(0xFF9E9E9E) else Color(0xFFD32F2F), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text((if (laUocTinh) "~" else "") + gioiHan, color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}
