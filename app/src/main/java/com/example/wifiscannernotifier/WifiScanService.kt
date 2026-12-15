package com.example.wifiscannernotifier

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class WifiScanService : Service() {

    private lateinit var wifiManager: WifiManager
    private lateinit var notificationManager: NotificationManager
    private var targetSsid: String = ""
    private var wasVisible = false
    private val handler = Handler(Looper.getMainLooper())
    private var scanning = false
    private var receiverRegistered = false

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                checkResults()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        targetSsid = intent?.getStringExtra("ssid") ?: ""
        wasVisible = false
        scanning = true

        if (!receiverRegistered) {
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(scanReceiver, filter)
            }
            receiverRegistered = true
        }

        val notification = createForegroundNotification("Мониторинг: $targetSsid")
        startForeground(1, notification)

        startPeriodicScan()
        return START_STICKY
    }

    private fun startPeriodicScan() {
        val runnable = object : Runnable {
            override fun run() {
                if (scanning) {
                    try {
                        wifiManager.startScan()
                    } catch (e: Exception) {
                        // ignore permission or other errors
                    }
                    handler.postDelayed(this, 25000)
                }
            }
        }
        handler.post(runnable)
    }

    private fun checkResults() {
        val results: List<ScanResult> = try {
            wifiManager.scanResults ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

        val found = results.any { it.SSID == targetSsid }

        if (found && !wasVisible) {
            sendAlertNotification()
            wasVisible = true
        } else if (!found) {
            wasVisible = false
        }
    }

    private fun sendAlertNotification() {
        val intent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, "wifi_alert_channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Точка доступа найдена!")
            .setContentText("Сеть \"$targetSsid\" появилась в зоне видимости")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(2, notification)
    }

    private fun createForegroundNotification(text: String): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, "wifi_foreground_channel")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("WiFi Scanner")
            .setContentText(text)
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val fgChannel = NotificationChannel(
                "wifi_foreground_channel",
                "WiFi Scanner Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val alertChannel = NotificationChannel(
                "wifi_alert_channel",
                "WiFi Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(fgChannel)
            notificationManager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        scanning = false
        handler.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            try {
                unregisterReceiver(scanReceiver)
            } catch (e: Exception) {}
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
