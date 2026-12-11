package com.argodrivequest

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class TripRecordingService : Service() {

    private lateinit var locationManager: LocationManager
    private lateinit var database: TripDatabase
    private var tripId: Long? = null
    private var lastSavedLocation: Location? = null
    private var lastSavedAt: Long = 0L
    private var locationUpdatesRegistered = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            saveLocationIfUseful(location)
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        database = TripDatabase(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                finishRecording()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                if (tripId == null) {
                    tripId = database.activeTripId() ?: database.startTrip()
                }
                startAsForeground()
                requestLocationUpdates()
                sendStateBroadcast(recording = true)
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @Suppress("MissingPermission")
    private fun requestLocationUpdates() {
        if (locationUpdatesRegistered) return
        val fineGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            sendStateBroadcast(recording = false, message = "Нет разрешения на геолокацию")
            finishRecording()
            return
        }

        val provider = if (fineGranted) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
        try {
            locationManager.requestLocationUpdates(
                provider,
                LOCATION_INTERVAL_MS,
                LOCATION_MIN_DISTANCE_M,
                listener,
                Looper.getMainLooper()
            )
            locationUpdatesRegistered = true
        } catch (_: SecurityException) {
            sendStateBroadcast(recording = false, message = "Не удалось запустить GPS")
            finishRecording()
        } catch (_: IllegalArgumentException) {
            sendStateBroadcast(recording = false, message = "Источник геолокации недоступен")
            finishRecording()
        }
    }

    private fun saveLocationIfUseful(location: Location) {
        val activeTrip = tripId ?: return
        // Keep noisy samples out of the first prototype. Map matching will apply stricter rules later.
        if (location.hasAccuracy() && location.accuracy > MAX_ACCEPTED_ACCURACY_M) return

        val previous = lastSavedLocation
        val now = System.currentTimeMillis()
        if (previous != null) {
            val distance = previous.distanceTo(location)
            val elapsed = now - lastSavedAt
            if (distance < LOCATION_MIN_DISTANCE_M && elapsed < MAX_STATIONARY_SAMPLE_INTERVAL_MS) return
        }

        database.insertPoint(
            tripId = activeTrip,
            timestamp = location.time,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracy = if (location.hasAccuracy()) location.accuracy else null,
            speed = if (location.hasSpeed()) location.speed else null,
            bearing = if (location.hasBearing()) location.bearing else null,
            provider = location.provider
        )
        lastSavedLocation = Location(location)
        lastSavedAt = now
        sendStateBroadcast(recording = true, message = "Запись поездки активна")
    }

    private fun finishRecording() {
        try {
            locationManager.removeUpdates(listener)
        } catch (_: Exception) {
            // Service may be stopping after location permission was revoked.
        }
        locationUpdatesRegistered = false
        (tripId ?: database.activeTripId())?.let(database::finishTrip)
        tripId = null
        sendStateBroadcast(recording = false, message = "Поездка завершена")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, TripRecordingService::class.java).setAction(ACTION_STOP)
        val stopPendingIntent = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("ARGO DriveQuest")
            .setContentText("Записываем поездку. GPS работает в фоне.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Завершить", stopPendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Запись поездки",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Постоянное уведомление во время записи GPS-маршрута"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun sendStateBroadcast(recording: Boolean, message: String = "") {
        sendBroadcast(
            Intent(ACTION_RECORDING_STATE).setPackage(packageName)
                .putExtra(EXTRA_RECORDING, recording)
                .putExtra(EXTRA_MESSAGE, message)
        )
    }

    override fun onDestroy() {
        try {
            locationManager.removeUpdates(listener)
        } catch (_: Exception) {
            // Ignore shutdown races.
        }
        locationUpdatesRegistered = false
        // Android may recreate a START_STICKY service; keep the active trip open.
        // Explicit stop and permission failures close it through finishRecording().
        database.close()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.argodrivequest.action.START_TRIP"
        const val ACTION_STOP = "com.argodrivequest.action.STOP_TRIP"
        const val ACTION_RECORDING_STATE = "com.argodrivequest.action.RECORDING_STATE"
        const val EXTRA_RECORDING = "recording"
        const val EXTRA_MESSAGE = "message"

        private const val CHANNEL_ID = "trip_recording"
        private const val NOTIFICATION_ID = 4101
        private const val STOP_REQUEST_CODE = 4102
        private const val LOCATION_INTERVAL_MS = 3_000L
        private const val LOCATION_MIN_DISTANCE_M = 5f
        private const val MAX_ACCEPTED_ACCURACY_M = 50f
        private const val MAX_STATIONARY_SAMPLE_INTERVAL_MS = 30_000L
    }
}
