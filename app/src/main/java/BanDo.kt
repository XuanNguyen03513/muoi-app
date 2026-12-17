package vn.muoi.troly

import android.location.Location
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.geojson.LineString
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textIgnorePlacement

/** Nền bản đồ OpenFreeMap: dữ liệu OpenStreetMap, miễn phí, không cần khóa. */
const val NEN_BAN_DO = "https://tiles.openfreemap.org/styles/liberty"

@Composable
fun BanDo(
    viTri: Location?,
    cameras: List<Camera>,
    modifier: Modifier = Modifier,
    cacTuyen: List<Tuyen> = emptyList(),
    tuyenChon: Int = 0,
    diemDen: DiaDiem? = null,
    diemDung: List<DiaDiem> = emptyList(),
    /** Cây xăng, trạm sạc, trạm dừng nghỉ cần hiện (dọc tuyến, hoặc quanh xe). */
    trams: List<Tram> = emptyList(),
    /** true: bản đồ chạy theo xe. false: đứng yên để xem toàn tuyến. */
    theoXe: Boolean = true,
    /** Nhấn giữ trên bản đồ để chọn điểm đến. */
    khiNhanGiu: (Double, Double) -> Unit = { _, _ -> },
) {
    val ngu = LocalContext.current
    val nhanGiu by rememberUpdatedState(khiNhanGiu)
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
            m.addOnMapLongClickListener { d -> nhanGiu(d.latitude, d.longitude); true }
            m.setStyle(Style.Builder().fromUri(NEN_BAN_DO)) { kieu ->
                // Tuyến đường: tuyến khác màu xám, tuyến đang chọn màu xanh đậm (vẽ dưới chấm camera).
                kieu.addSource(GeoJsonSource("tuyen_khac"))
                kieu.addLayer(
                    LineLayer("tuyen_khac", "tuyen_khac").withProperties(
                        lineColor("#90A4AE"), lineWidth(6f),
                        lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                kieu.addSource(GeoJsonSource("tuyen_chon"))
                kieu.addLayer(
                    LineLayer("tuyen_vien", "tuyen_chon").withProperties(
                        lineColor("#FFFFFF"), lineWidth(10f),
                        lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                kieu.addLayer(
                    LineLayer("tuyen_chon", "tuyen_chon").withProperties(
                        lineColor("#1565C0"), lineWidth(7f),
                        lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                    )
                )
                kieu.addSource(GeoJsonSource("dung"))
                kieu.addLayer(
                    CircleLayer("dung", "dung").withProperties(
                        circleRadius(9f), circleColor("#F57C00"),
                        circleStrokeWidth(3f), circleStrokeColor("#FFFFFF"),
                    )
                )
                kieu.addSource(GeoJsonSource("dich"))
                kieu.addLayer(
                    CircleLayer("dich", "dich").withProperties(
                        circleRadius(11f), circleColor("#D32F2F"),
                        circleStrokeWidth(3f), circleStrokeColor("#FFFFFF"),
                    )
                )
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
                // Trạm: Petrolimex xanh dương chữ P, cây xăng khác xám chữ X, trạm sạc xanh lá chữ S, dừng nghỉ nâu chữ N.
                kieu.addSource(GeoJsonSource("tram"))
                kieu.addLayer(
                    CircleLayer("tram", "tram").withProperties(
                        circleRadius(11f),
                        circleColor(
                            Expression.match(
                                Expression.get("kieu"), Expression.literal("#757575"),
                                Expression.stop("plx", "#1565C0"),
                                Expression.stop("sac", "#2E7D32"),
                                Expression.stop("dung_nghi", "#6D4C41"),
                            )
                        ),
                        circleStrokeWidth(2f),
                        circleStrokeColor("#FFFFFF"),
                    )
                )
                kieu.addLayer(
                    SymbolLayer("tram_chu", "tram").withProperties(
                        textField(Expression.get("chu")),
                        textSize(13f),
                        textColor("#FFFFFF"),
                        textFont(arrayOf("Noto Sans Bold")),
                        textAllowOverlap(true),
                        textIgnorePlacement(true),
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

    LaunchedEffect(trams, banDo) {
        val m = banDo ?: return@LaunchedEffect
        val ds = trams.map { t ->
            val kieu = when {
                t.loai == "xang" && t.laPetrolimex -> "plx"
                else -> t.loai
            }
            val chu = when (kieu) { "plx" -> "P"; "xang" -> "X"; "sac" -> "S"; else -> "N" }
            Feature.fromGeometry(Point.fromLngLat(t.lon, t.lat)).apply {
                addStringProperty("kieu", kieu)
                addStringProperty("chu", chu)
            }
        }
        m.style?.getSourceAs<GeoJsonSource>("tram")?.setGeoJson(FeatureCollection.fromFeatures(ds))
    }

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

    // Vẽ các tuyến và điểm đến; khi có tuyến mới thì thu bản đồ lại cho thấy trọn tuyến.
    LaunchedEffect(cacTuyen, tuyenChon, diemDen, diemDung, banDo) {
        val m = banDo ?: return@LaunchedEffect
        val kieu = m.style ?: return@LaunchedEffect
        fun duong(t: Tuyen) = Feature.fromGeometry(
            LineString.fromLngLats(List(t.lat.size) { Point.fromLngLat(t.lon[it], t.lat[it]) })
        )
        val chon = cacTuyen.getOrNull(tuyenChon)
        kieu.getSourceAs<GeoJsonSource>("tuyen_khac")?.setGeoJson(
            FeatureCollection.fromFeatures(cacTuyen.filterIndexed { i, _ -> i != tuyenChon }.map { duong(it) })
        )
        kieu.getSourceAs<GeoJsonSource>("tuyen_chon")?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(chon?.let { duong(it) }))
        )
        kieu.getSourceAs<GeoJsonSource>("dung")?.setGeoJson(
            FeatureCollection.fromFeatures(diemDung.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
        )
        kieu.getSourceAs<GeoJsonSource>("dich")?.setGeoJson(
            FeatureCollection.fromFeatures(listOfNotNull(diemDen?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }))
        )
        if (!theoXe && chon != null && chon.lat.size >= 2) {
            val khungTuyen = LatLngBounds.Builder()
                .includes(List(chon.lat.size) { LatLng(chon.lat[it], chon.lon[it]) })
                .build()
            val dp = ngu.resources.displayMetrics.density
            val cao = khung.height.takeIf { it > 0 } ?: (800 * dp).toInt()
            // Chừa chỗ cho ô tìm kiếm ở trên và bảng chọn tuyến ở dưới.
            try {
                m.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(
                        khungTuyen, (40 * dp).toInt(), (150 * dp).toInt(), (40 * dp).toInt(), (cao * 0.48).toInt()
                    ), 700
                )
                daCanhLanDau = true
            } catch (e: Exception) { }
        } else if (!theoXe && diemDen != null) {
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(diemDen.lat, diemDen.lon), 15.0), 700)
        }
    }

    // Bắt đầu chạy theo xe (bấm Đi): lần vị trí tới sẽ phóng to lại vào chỗ xe.
    LaunchedEffect(theoXe) { if (theoXe) daCanhLanDau = false }

    LaunchedEffect(viTri, banDo) {
        val m = banDo ?: return@LaunchedEffect
        val l = viTri ?: return@LaunchedEffect
        m.style?.getSourceAs<GeoJsonSource>("xe")?.setGeoJson(Point.fromLngLat(l.longitude, l.latitude))
        val dich = LatLng(l.latitude, l.longitude)
        if (!theoXe) {
            if (!daCanhLanDau && diemDen == null) { m.moveCamera(CameraUpdateFactory.newLatLngZoom(dich, 16.0)); daCanhLanDau = true }
        } else if (!daCanhLanDau) {
            // Lần đầu: phóng to vào chỗ xe. Các lần sau chỉ dời theo xe, giữ mức phóng to anh đang xem.
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(dich, 16.0))
            daCanhLanDau = true
        } else {
            m.animateCamera(CameraUpdateFactory.newLatLng(dich), 800)
        }
    }
}
