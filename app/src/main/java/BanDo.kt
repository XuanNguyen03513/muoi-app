package vn.muoi.troly

import android.location.Location
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

/** Nền bản đồ OpenFreeMap: dữ liệu OpenStreetMap, miễn phí, không cần khóa. */
const val NEN_BAN_DO = "https://tiles.openfreemap.org/styles/liberty"

@Composable
fun BanDo(viTri: Location?, modifier: Modifier = Modifier) {
    val ngu = LocalContext.current
    val vongDoi = LocalLifecycleOwner.current.lifecycle
    val khung = remember { MapView(ngu).apply { onCreate(null) } }
    var banDo by remember { mutableStateOf<MapLibreMap?>(null) }
    var daCanhLanDau by remember { mutableStateOf(false) }

    DisposableEffect(vongDoi) {
        var daHuy = false
        val theoDoi = LifecycleEventObserver { _, suKien ->
            when (suKien) {
                Lifecycle.Event.ON_START -> khung.onStart()
                Lifecycle.Event.ON_RESUME -> khung.onResume()
                Lifecycle.Event.ON_PAUSE -> khung.onPause()
                Lifecycle.Event.ON_STOP -> khung.onStop()
                Lifecycle.Event.ON_DESTROY -> { khung.onDestroy(); daHuy = true }
                else -> {}
            }
        }
        vongDoi.addObserver(theoDoi)
        onDispose {
            vongDoi.removeObserver(theoDoi)
            // Giải phóng bản đồ đúng một lần, tránh tốn bộ nhớ.
            if (!daHuy) {
                khung.onPause(); khung.onStop(); khung.onDestroy()
            }
        }
    }

    AndroidView(modifier = modifier, factory = {
        khung.getMapAsync { m ->
            // Ghi công OpenStreetMap phải nhìn thấy được: đưa lên góc trên, tránh bị bảng tốc độ phía dưới che.
            val dp = ngu.resources.displayMetrics.density
            val tren = (48 * dp).toInt()
            m.uiSettings.logoGravity = android.view.Gravity.TOP or android.view.Gravity.START
            m.uiSettings.setLogoMargins((8 * dp).toInt(), tren, 0, 0)
            m.uiSettings.attributionGravity = android.view.Gravity.TOP or android.view.Gravity.END
            m.uiSettings.setAttributionMargins(0, tren, (8 * dp).toInt(), 0)
            m.uiSettings.isCompassEnabled = false
            m.cameraPosition = CameraPosition.Builder()
                .target(LatLng(21.0285, 105.8542))   // Hồ Gươm, khi chưa có GPS
                .zoom(12.0)
                .build()
            m.setStyle(Style.Builder().fromUri(NEN_BAN_DO)) { kieu ->
                kieu.addSource(GeoJsonSource("xe"))
                kieu.addLayer(
                    CircleLayer("xe", "xe").withProperties(
                        circleRadius(9f),
                        circleColor("#2E86FF"),
                        circleStrokeWidth(3f),
                        circleStrokeColor("#FFFFFF"),
                    )
                )
                banDo = m
            }
        }
        khung
    })

    LaunchedEffect(viTri, banDo) {
        val m = banDo ?: return@LaunchedEffect
        val l = viTri ?: return@LaunchedEffect
        m.style?.getSourceAs<GeoJsonSource>("xe")?.setGeoJson(Point.fromLngLat(l.longitude, l.latitude))
        val dich = LatLng(l.latitude, l.longitude)
        if (!daCanhLanDau) {
            // Lần đầu: phóng to vào chỗ xe. Các lần sau chỉ dời theo xe, giữ mức phóng to anh đang xem.
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(dich, 16.0))
            daCanhLanDau = true
        } else {
            m.animateCamera(CameraUpdateFactory.newLatLng(dich), 800)
        }
    }
}
