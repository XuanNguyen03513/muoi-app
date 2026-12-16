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
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory.circleOpacity

/** Nền bản đồ OpenFreeMap: dữ liệu OpenStreetMap, miễn phí, không cần khóa. */
const val NEN_BAN_DO = "https://tiles.openfreemap.org/styles/liberty"

@Composable
fun BanDo(viTri: Location?, cameras: List<Camera>, modifier: Modifier = Modifier) {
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
                // Chấm camera: đỏ = đèn đỏ, cam = tốc độ, tím = phạt nguội/giám sát. Chấm nhạt = chưa chắc.
                kieu.addSource(GeoJsonSource("camera"))
                kieu.addLayer(
                    CircleLayer("camera", "camera").withProperties(
                        circleRadius(6f),
                        circleColor(
                            Expression.match(
                                Expression.get("loai"), Expression.literal("#8E24AA"),
                                Expression.stop("den_do", "#E53935"),
                                Expression.stop("toc_do", "#FB8C00"),
                                Expression.stop("di_dong", "#FB8C00"),
                            )
                        ),
                        circleOpacity(
                            Expression.match(
                                Expression.get("tin_cay"), Expression.literal(1.0f),
                                Expression.stop("thap", 0.45f),
                            )
                        ),
                        circleStrokeWidth(1.5f),
                        circleStrokeColor("#FFFFFF"),
                    )
                )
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

    LaunchedEffect(cameras, banDo) {
        val m = banDo ?: return@LaunchedEffect
        val ds = cameras.map { c ->
            Feature.fromGeometry(Point.fromLngLat(c.lon, c.lat)).apply {
                addStringProperty("loai", c.loai)
                addStringProperty("tin_cay", c.tinCay)
            }
        }
        m.style?.getSourceAs<GeoJsonSource>("camera")?.setGeoJson(FeatureCollection.fromFeatures(ds))
    }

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
