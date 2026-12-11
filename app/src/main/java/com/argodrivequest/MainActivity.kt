package com.argodrivequest

import android.Manifest
import android.graphics.Color
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DEVELOPMENT_STYLE_URL = "https://demotiles.maplibre.org/style.json"
private val INITIAL_CAMERA = LatLng(55.751244, 37.618423)
private const val TRIP_SOURCE_ID = "argo-trip-track-source"
private const val TRIP_LAYER_ID = "argo-trip-track-line"

class MainActivity : ComponentActivity() {
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private lateinit var locationManager: LocationManager
    private var locationUpdatesActive = false
    private lateinit var tripDatabase: TripDatabase
    private var tripHistory by mutableStateOf(emptyList<TripSummary>())
    private var showTripHistory by mutableStateOf(false)
    private var isRecording by mutableStateOf(false)
    private var pendingTripStart = false
    private var recordingMessage by mutableStateOf("Поездка не записывается")

    private val recordingReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == TripRecordingService.ACTION_RECORDING_STATE) {
                isRecording = intent.getBooleanExtra(TripRecordingService.EXTRA_RECORDING, false)
                recordingMessage = intent.getStringExtra(TripRecordingService.EXTRA_MESSAGE)
                    ?: recordingMessage
                if (!isRecording) refreshTripHistory()
            }
        }
    }
    private var hasLocationPermission by mutableStateOf(false)
    private var locationStatus by mutableStateOf("Местоположение не определено")
    private var currentAccuracy by mutableStateOf<Float?>(null)

    private val locationListener = LocationListener { location ->
        currentAccuracy = location.accuracy
        locationStatus = if (location.hasAccuracy()) {
            "GPS · точность около ${location.accuracy.toInt()} м"
        } else {
            "Местоположение получено"
        }
        map?.animateCamera(
            CameraUpdateFactory.newLatLngZoom(
                LatLng(location.latitude, location.longitude),
                15.5
            )
        )
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            hasLocationPermission =
                result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true

            if (hasLocationPermission) {
                locationStatus = "Ищем спутники и сеть…"
                startLocationUpdates()
                if (pendingTripStart) {
                    pendingTripStart = false
                    startTripService()
                }
            } else {
                pendingTripStart = false
                locationStatus = "Доступ к геолокации не предоставлен"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        tripDatabase = TripDatabase(this)
        refreshTripHistory()
        hasLocationPermission = hasLocationPermission()

        setContent {
            DriveQuestTheme {
                DriveQuestMapScreen(
                    status = locationStatus,
                    accuracy = currentAccuracy,
                    isRecording = isRecording,
                    recordingMessage = recordingMessage,
                    onTripToggle = ::onTripToggle,
                    onLocate = ::onLocatePressed,
                    tripHistory = tripHistory,
                    showTripHistory = showTripHistory,
                    onHistoryToggle = { showTripHistory = !showTripHistory; refreshTripHistory() },
                    onTripSelected = ::showTripOnMap,
                    onMapCreated = ::attachMapView
                )
            }
        }
    }

    private fun attachMapView(view: MapView) {
        mapView = view
        view.onCreate(null)
        view.getMapAsync { mapLibreMap ->
            map = mapLibreMap
            mapLibreMap.cameraPosition = CameraPosition.Builder()
                .target(INITIAL_CAMERA)
                .zoom(10.0)
                .build()

            mapLibreMap.setStyle(Style.Builder().fromUri(DEVELOPMENT_STYLE_URL)) { style ->
                ensureTripLayer(style)
                tripHistory.firstOrNull()?.let { drawTrip(it.id) }
                if (hasLocationPermission) startLocationUpdates()
            }
        }
    }

    private fun refreshTripHistory() {
        if (!::tripDatabase.isInitialized) return
        tripHistory = tripDatabase.getTripSummaries()
    }

    private fun showTripOnMap(tripId: Long) {
        drawTrip(tripId)
        showTripHistory = false
    }

    private fun ensureTripLayer(style: Style) {
        if (style.getSource(TRIP_SOURCE_ID) == null) {
            style.addSource(GeoJsonSource(TRIP_SOURCE_ID, FeatureCollection.fromFeatures(emptyArray<Feature>())))
        }
        if (style.getLayer(TRIP_LAYER_ID) == null) {
            style.addLayer(
                LineLayer(TRIP_LAYER_ID, TRIP_SOURCE_ID).withProperties(
                    PropertyFactory.lineColor(Color.parseColor("#35BDF2")),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineCap("round"),
                    PropertyFactory.lineJoin("round")
                )
            )
        }
    }

    private fun drawTrip(tripId: Long) {
        val style = map?.style ?: return
        ensureTripLayer(style)
        val stats = TripStatsCalculator.calculate(tripDatabase.getTrackPoints(tripId))
        val collection = if (stats.acceptedPoints.size >= 2) {
            val coordinates = stats.acceptedPoints.map { Point.fromLngLat(it.longitude, it.latitude) }
            FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(coordinates)))
        } else {
            FeatureCollection.fromFeatures(emptyArray<Feature>())
        }
        style.getSourceAs<GeoJsonSource>(TRIP_SOURCE_ID)?.setGeoJson(collection)
        if (stats.acceptedPoints.size >= 2) {
            val boundsBuilder = org.maplibre.android.geometry.LatLngBounds.Builder()
            stats.acceptedPoints.forEach { boundsBuilder.include(LatLng(it.latitude, it.longitude)) }
            map?.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 72))
        } else if (stats.acceptedPoints.size == 1) {
            map?.animateCamera(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(stats.acceptedPoints.first().latitude, stats.acceptedPoints.first().longitude),
                    16.0
                )
            )
        }
    }

    private fun onTripToggle() {
        if (isRecording) {
            val stopIntent = Intent(this, TripRecordingService::class.java).setAction(TripRecordingService.ACTION_STOP)
            startService(stopIntent)
            isRecording = false
            recordingMessage = "Завершаем поездку…"
            return
        }
        if (!hasLocationPermission()) {
            pendingTripStart = true
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        startTripService()
    }

    private fun startTripService() {
        val startIntent = Intent(this, TripRecordingService::class.java)
            .setAction(TripRecordingService.ACTION_START)
        ContextCompat.startForegroundService(this, startIntent)
        isRecording = true
        recordingMessage = "Запускаем запись поездки…"
    }

    private fun onLocatePressed() {
        if (hasLocationPermission()) {
            hasLocationPermission = true
            locationStatus = "Ищем ваше местоположение…"
            startLocationUpdates()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @Suppress("MissingPermission")
    private fun startLocationUpdates() {
        if (!hasLocationPermission() || locationUpdatesActive) return
        try {
            val provider = if (
                ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            ) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER

            locationManager.requestLocationUpdates(provider, 2_000L, 5f, locationListener)
            locationUpdatesActive = true
            val lastKnown = locationManager.getLastKnownLocation(provider)
            if (lastKnown != null) locationListener.onLocationChanged(lastKnown)
            else locationStatus = "Ожидаем первое определение координат…"
        } catch (error: SecurityException) {
            locationStatus = "Нет разрешения на геолокацию"
        } catch (error: IllegalArgumentException) {
            locationStatus = "Источник геолокации недоступен"
        }
    }

    private fun stopLocationUpdates() {
        if (!locationUpdatesActive) return
        locationManager.removeUpdates(locationListener)
        locationUpdatesActive = false
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(TripRecordingService.ACTION_RECORDING_STATE)
        ContextCompat.registerReceiver(this, recordingReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        mapView?.onStart()
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
        if (hasLocationPermission && !locationUpdatesActive) startLocationUpdates()
    }

    override fun onPause() {
        stopLocationUpdates()
        mapView?.onPause()
        super.onPause()
    }

    override fun onStop() {
        try { unregisterReceiver(recordingReceiver) } catch (_: IllegalArgumentException) { }
        mapView?.onStop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        mapView?.onSaveInstanceState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView?.onLowMemory()
    }

    override fun onDestroy() {
        stopLocationUpdates()
        mapView?.onDestroy()
        tripDatabase.close()
        mapView = null
        map = null
        super.onDestroy()
    }
}

@Composable
private fun DriveQuestTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), content = content)
}

@Composable
private fun DriveQuestMapScreen(
    status: String,
    accuracy: Float?,
    isRecording: Boolean,
    recordingMessage: String,
    onTripToggle: () -> Unit,
    onLocate: () -> Unit,
    tripHistory: List<TripSummary>,
    showTripHistory: Boolean,
    onHistoryToggle: () -> Unit,
    onTripSelected: (Long) -> Unit,
    onMapCreated: (MapView) -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    MapLibre.getInstance(context)
                    MapView(context).also(onMapCreated)
                }
            )

            Surface(
                modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text("ARGO DriveQuest", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Исследуй реальные дороги",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                tonalElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(status, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            recordingMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (accuracy != null) {
                            Text(
                                "Последняя точность: ${accuracy.toInt()} м",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onHistoryToggle) { Text("Поездки") }
                        Button(onClick = onLocate) { Text("Моё место") }
                        Button(onClick = onTripToggle) {
                            Text(if (isRecording) "Завершить поездку" else "Начать поездку")
                        }
                    }
                }
            }

            if (showTripHistory) {
                Surface(
                    modifier = Modifier.align(Alignment.Center).fillMaxWidth().padding(20.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                    tonalElevation = 12.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("История поездок", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            Button(onClick = onHistoryToggle) { Text("Закрыть") }
                        }
                        if (tripHistory.isEmpty()) {
                            Text("Сохранённых поездок пока нет.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                                items(tripHistory, key = { it.id }) { trip ->
                                    Button(
                                        onClick = { onTripSelected(trip.id) },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    ) {
                                        Column {
                                            Text("Поездка #${trip.id} · ${formatTripDate(trip.startedAt)}")
                                            Text(
                                                "${formatDistance(trip.distanceMeters)} · ${trip.pointCount} точек · ${formatTripDuration(trip)}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTripDate(timestamp: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun formatDistance(meters: Double): String =
    if (meters >= 1_000.0) String.format(Locale.getDefault(), "%.2f км", meters / 1_000.0)
    else String.format(Locale.getDefault(), "%.0f м", meters)

private fun formatTripDuration(trip: TripSummary): String {
    val end = trip.endedAt ?: System.currentTimeMillis()
    val minutes = ((end - trip.startedAt).coerceAtLeast(0L) / 60_000L)
    return "${minutes / 60} ч ${minutes % 60} мин"
}
