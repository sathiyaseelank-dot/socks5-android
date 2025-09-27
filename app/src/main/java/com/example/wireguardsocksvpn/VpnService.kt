package com.example.wireguardsocksvpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import java.io.IOException

class MyVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private var isRunning = false

    private var socksServer: com.example.wireguardsocksvpn.socks.EmbeddedSocksServer? = null
    private var tun2socksController: Tun2SocksController? = null

companion object {
        const val TAG = "MyVpnService"
        const val NOTIFICATION_CHANNEL_ID = "vpn_service_channel"
        const val NOTIFICATION_ID = 1

        // VPN configuration
        const val VPN_ADDRESS = "10.8.0.2"
        const val VPN_ROUTE = "0.0.0.0/0"
        const val VPN_MTU = 1500

// SOCKS configuration (embedded server defaults to localhost)
        const val SOCKS_SERVER = "127.0.0.1"
        const val SOCKS_PORT = 0 // 0 = assign ephemeral; we will capture the actual port at runtime

        // Intent actions for service control
        const val ACTION_START = "com.example.wireguardsocksvpn.ACTION_START"
        const val ACTION_STOP = "com.example.wireguardsocksvpn.ACTION_STOP"
        const val ACTION_STATUS = "com.example.wireguardsocksvpn.ACTION_STATUS"
        const val ACTION_REQUEST_STATUS = "com.example.wireguardsocksvpn.ACTION_REQUEST_STATUS"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startVpn()
            ACTION_STOP -> stopVpn()
            ACTION_REQUEST_STATUS -> broadcastStatus(isRunning)
            else -> {
                // If the service is started without an explicit action,
                // it might be an always-on VPN connection.
                startVpn()
            }
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "VPN Service",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "VPN service channel"
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun startVpn() {
        if (isRunning) {
            Log.d(TAG, "VPN is already running.")
            return
        }

        try {
            val builder = Builder()
            builder.setSession("WireGuard SOCKS VPN")
            builder.addAddress(VPN_ADDRESS, 24)
            builder.addRoute(VPN_ROUTE, 0)
            builder.setMtu(VPN_MTU)
            builder.setBlocking(true)
            builder.addDnsServer("8.8.8.8")
            builder.addDnsServer("8.8.4.4")

            vpnInterface = builder.establish()

            if (vpnInterface == null) {
                Log.e(TAG, "Failed to establish VPN interface. Permission revoked?")
                stopSelf()
                return
            }

            startForegroundService()

            // Get the file descriptor using the correct method
            val tunFd = vpnInterface!!.detachFd()
            try {
                vpnInterface?.close()
            } catch (e: IOException) {
                Log.e(TAG, "Error closing VPN interface after detaching FD: ${e.message}")
            }
            vpnInterface = null // Null out the reference

            // Start embedded SOCKS5 if not running
            val configuredPort = Prefs.getSocksPort(this)
            val socks = socksServer ?: com.example.wireguardsocksvpn.socks.EmbeddedSocksServer(
                host = java.net.InetAddress.getByName(SOCKS_SERVER),
                port = if (configuredPort > 0) configuredPort else 0
            )
            val localSocksPort = socks.start()
            socksServer = socks

            // Choose tun2socks backend: prefer Go AAR, fallback to JNI
            val backend: com.example.wireguardsocksvpn.tun.Tun2SocksBackend =
                com.example.wireguardsocksvpn.tun.GoTun2SocksBackend().takeIf { it.isRunning() || true /* class check happens on start */ }
                    ?: com.example.wireguardsocksvpn.tun.JniTun2SocksBackend()

            val started = backend.start(
                tunFd = tunFd,
                socksServer = SOCKS_SERVER,
                socksPort = localSocksPort, // Use the actual ephemeral port
                isUdpEnabled = true,
                dnsServers = "8.8.8.8,8.8.4.4",
                callback = object : com.example.wireguardsocksvpn.tun.Tun2SocksBackend.Callback {
                    override fun onStarted() { Log.d(TAG, "tun2socks started") }
                    override fun onStopped() { Log.d(TAG, "tun2socks stopped") }
                    override fun onError(message: String) { Log.e(TAG, "tun2socks error: $message") }
                }
            )
            // Keep reference only if it's the JNI controller; Go backend has only static calls
            tun2socksController = if (backend is com.example.wireguardsocksvpn.tun.JniTun2SocksBackend) Tun2SocksController() else null

            if (!started) {
                Log.e(TAG, "Failed to start tun2socks; stopping service")
                stopSelf()
                broadcastStatus(false)
                return
            }

            isRunning = true
            Log.d(TAG, "VPN service started successfully")
            broadcastStatus(true)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting VPN: ${e.message}")
            stopSelf()
            broadcastStatus(false)
        }
    }

    private fun startForegroundService() {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE
        )

val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("WireGuard SOCKS VPN")
            .setContentText("VPN is running")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

startForeground(NOTIFICATION_ID, notification)
    }

    private fun startTun2Socks(tunFd: Int) {
        // This method will be implemented in your native code (JNI)
        // You would typically call a native method here, like:
        // nativeStartTun2Socks(tunFd, SOCKS_SERVER, SOCKS_PORT)
        Log.d(TAG, "Starting tun2socks with FD: $tunFd, SOCKS: $SOCKS_SERVER:$SOCKS_PORT")
        // The native code is now responsible for closing the tunFd.
    }

    private fun stopVpn() {
        if (!isRunning) return
        isRunning = false

// Stop tun2socks and embedded SOCKS
        // Try both backends: JNI controller and Go AAR static
        try { tun2socksController?.stop() } catch (_: Exception) {}
        try { com.example.wireguardsocksvpn.tun.GoTun2SocksBackend().stop() } catch (_: Exception) {}
        tun2socksController = null
        try { socksServer?.stop() } catch (_: Exception) {}
        socksServer = null

        // Close the VPN interface if it was not detached
        try {
            vpnInterface?.close()
        } catch (e: IOException) {
            Log.e(TAG, "Error closing VPN interface: ${e.message}")
        }
        vpnInterface = null

        stopForeground(true)
        stopSelf()

        Log.d(TAG, "VPN service stopped")
        broadcastStatus(false)
    }

    private fun broadcastStatus(isConnected: Boolean) {
        val intent = Intent(ACTION_STATUS).apply {
            putExtra("connected", isConnected)
        }
        sendBroadcast(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // stopVpn() is called when the service is destroyed,
        // so no need to repeat here.
    }

    override fun onRevoke() {
        super.onRevoke()
        Log.d(TAG, "VPN permission revoked by system. Stopping.")
        stopVpn()
    }
}
