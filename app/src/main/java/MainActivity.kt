package vn.muoi.troly

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import kotlin.math.roundToInt

/** Chữ trên màn hình khởi động. Đổi khi chủ dự án cho biết tên cần ghi. */
const val SAN_PHAM_CUA = "Sản phẩm của bố ku Hải"

/** Quá số giây này không có tín hiệu GPS mới thì báo mất GPS (ví dụ khi vào hầm). */
const val GPS_CU_GIAY = 5

private val XanhDam = Color(0xFF0E1A2B)
private val Vang = Color(0xFFF2B33D)
private val Do = Color(0xFFB3261E)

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
    ContextCompat.checkSelfPermission(ngu, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun gpsDangBat(ngu: Context) =
    (ngu.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
        .isProviderEnabled(LocationManager.GPS_PROVIDER)

private fun batDauChuyenDi(ngu: Context) =
    ContextCompat.startForegroundService(ngu, Intent(ngu, ChuyenDiService::class.java))

@Composable
fun ManHinhChinh() {
    val ngu = LocalContext.current
    val viTri by TrangThai.viTri.collectAsState()
    val dangChay by TrangThai.dangChay.collectAsState()
    val loiDichVu by TrangThai.loi.collectAsState()
    val loiGiong by TrangThai.loiGiong.collectAsState()
    val tinhHinh by TrangThai.tinhHinh.collectAsState()
    val moTaDuLieu by TrangThai.moTaDuLieu.collectAsState()
    val cameras by TrangThai.cameras.collectAsState()
    LaunchedEffect(Unit) { DuLieuChung.napNeuCan(ngu) }
    var canhBao by remember { mutableStateOf<String?>(null) }
    var canMoCaiDatApp by remember { mutableStateOf(false) }

    // Đồng hồ mỗi giây: để biết GPS có bị mất không và GPS của máy có đang bật không.
    var bayGio by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
    var gpsBat by remember { mutableStateOf(gpsDangBat(ngu)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            bayGio = SystemClock.elapsedRealtimeNanos()
            gpsBat = gpsDangBat(ngu)
        }
    }

    val xinQuyen = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { ketQua ->
        if (ketQua[Manifest.permission.ACCESS_FINE_LOCATION] == true || coQuyenViTri(ngu)) {
            canhBao = null
            canMoCaiDatApp = false
            batDauChuyenDi(ngu)
        } else {
            canhBao = "Muối cần quyền Vị trí CHÍNH XÁC để cảnh báo camera. " +
                "Anh bấm nút dưới, vào Quyền → Vị trí → chọn \"Chỉ cho phép khi dùng ứng dụng\" và bật \"Dùng vị trí chính xác\"."
            canMoCaiDatApp = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        BanDo(viTri, cameras, Modifier.fillMaxSize())

        // Thông báo lỗi ở trên cùng.
        val loi = when {
            !gpsBat -> "GPS (Vị trí) của điện thoại đang TẮT. Anh bấm để bật."
            canhBao != null -> canhBao
            loiDichVu != null -> loiDichVu
            loiGiong != null -> loiGiong
            else -> null
        }
        if (loi != null) {
            Column(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Do).statusBarsPadding().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(loi, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
                if (!gpsBat) {
                    TextButton(onClick = { ngu.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) {
                        Text("Mở cài đặt Vị trí", color = Vang, fontSize = 17.sp)
                    }
                } else if (loiGiong != null && canhBao == null && loiDichVu == null) {
                    TextButton(onClick = {
                        try { ngu.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                        catch (e: Exception) { ngu.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    }) { Text("Mở cài đặt giọng đọc", color = Vang, fontSize = 17.sp) }
                } else if (canMoCaiDatApp) {
                    TextButton(onClick = {
                        ngu.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ngu.packageName))
                        )
                    }) { Text("Mở cài đặt quyền của Muối", color = Vang, fontSize = 17.sp) }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(XanhDam.copy(alpha = 0.92f))
                .navigationBarsPadding()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val tuoiGiay = viTri?.let { (bayGio - it.elapsedRealtimeNanos) / 1_000_000_000L }
            val gpsMoi = tuoiGiay != null && tuoiGiay <= GPS_CU_GIAY
            val tocDo = viTri?.takeIf { gpsMoi && it.hasSpeed() }?.let { (it.speed * 3.6f).roundToInt() }
            val th = tinhHinh
            val cam = th?.cameraToi
            val camM = th?.khoangCachCameraM
            if (dangChay && cam != null && camM != null) {
                Text(
                    tenCamera(cam.loai) + " · " + camM + " m" + (if (cam.tinCay == "thap") " (chưa chắc)" else ""),
                    color = Vang, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                )
                if (cam.moTa.isNotEmpty()) Text(cam.moTa, color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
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
                color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold,
            )
            }
            if (dangChay && gpsMoi) {
                val saiSo = viTri?.takeIf { it.hasAccuracy() }?.accuracy?.roundToInt()
                val tuVeTinh = viTri?.provider == LocationManager.GPS_PROVIDER || viTri?.hasSpeed() == true
                if (saiSo != null) Text(
                    if (tuVeTinh) "GPS chính xác khoảng ±$saiSo m" else "Vị trí tạm theo Wi-Fi/mạng, sai số ±$saiSo m",
                    color = Color(0xFFB0BEC5), fontSize = 14.sp,
                )
            }
            Button(
                onClick = {
                    if (dangChay) {
                        ngu.stopService(Intent(ngu, ChuyenDiService::class.java))
                    } else if (coQuyenViTri(ngu)) {
                        // Đã có quyền: vẫn xin quyền thông báo nếu chưa có, rồi bắt đầu.
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(ngu, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            xinQuyen.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        } else {
                            batDauChuyenDi(ngu)
                        }
                    } else {
                        val quyen = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        )
                        if (Build.VERSION.SDK_INT >= 33) quyen += Manifest.permission.POST_NOTIFICATIONS
                        xinQuyen.launch(quyen.toTypedArray())
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (dangChay) Do else Vang),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(72.dp),
            ) {
                Text(
                    if (dangChay) "Kết thúc chuyến đi" else "Bắt đầu chuyến đi",
                    fontSize = 24.sp, color = if (dangChay) Color.White else XanhDam,
                )
            }
            Text(moTaDuLieu, color = Color(0xFF90A4AE), fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp))
        }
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
