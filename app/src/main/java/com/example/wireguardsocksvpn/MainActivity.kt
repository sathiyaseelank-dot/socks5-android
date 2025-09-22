package com.example.wireguardsocksvpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.TextView
import android.widget.ScrollView

class MainActivity : AppCompatActivity() {
    private lateinit var btnConnect: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
private lateinit var scrollView: ScrollView

    private val vpnStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val connected = intent?.getBooleanExtra("connected", false) ?: false
            logMessage("VPN status received: connected=$connected")
            updateUi(connected)
        }
    }

companion object {
        private const val VPN_PERMISSION_REQUEST_CODE = 1001
        const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

btnConnect = findViewById(R.id.btnConnect)
        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        scrollView = findViewById(R.id.svLog)
        findViewById<Button>(R.id.btnSettings)?.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        btnConnect.setOnClickListener {
            if (isServiceRunning()) {
                stopVpn()
            } else {
                startVpn()
            }
        }
    }

override fun onResume() {
        super.onResume()
        registerReceiver(vpnStatusReceiver, IntentFilter(MyVpnService.ACTION_STATUS))
        // Request the current status from the VpnService
        val statusIntent = Intent(this, MyVpnService::class.java).apply {
            action = MyVpnService.ACTION_REQUEST_STATUS
        }
        startService(statusIntent)
    }

    override fun onPause() {
        super.onPause()
        unregisterReceiver(vpnStatusReceiver)
    }

    private fun isServiceRunning(): Boolean {
        // This is a simple check; a more robust solution would involve binding to the service.
        // For this example, we'll rely on the VPN status broadcast.
        return isVpnActive()
    }

    private fun isVpnActive(): Boolean {
        val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return connectivityManager.activeNetwork?.let { network ->
            connectivityManager.getNetworkCapabilities(network)?.hasTransport(
                NetworkCapabilities.TRANSPORT_VPN
            ) ?: false
        } ?: false
    }

private fun startVpn() {
        logMessage("Requesting VPN connection...")
        val intent = android.net.VpnService.prepare(this)
        if (intent != null) {
            startActivityForResult(intent, VPN_PERMISSION_REQUEST_CODE)
        } else {
            // Permission already granted, start service directly
            startVpnService()
        }
    }

private fun startVpnService() {
        val serviceIntent = Intent(this, MyVpnService::class.java).apply {
            action = MyVpnService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

private fun stopVpn() {
        logMessage("Stopping VPN...")
        val serviceIntent = Intent(this, MyVpnService::class.java).apply {
            action = MyVpnService.ACTION_STOP
        }
        startService(serviceIntent)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
if (requestCode == VPN_PERMISSION_REQUEST_CODE) {
            if (resultCode == RESULT_OK) {
                logMessage("VPN permission granted, starting service...")
                startVpnService()
            } else {
                logMessage("VPN permission denied")
            }
        }
    }

    private fun updateUi(isConnected: Boolean) {
        runOnUiThread {
            if (isConnected) {
                btnConnect.text = "Stop VPN"
                tvStatus.text = "Status: Connected"
            } else {
                btnConnect.text = "Start VPN"
                tvStatus.text = "Status: Disconnected"
            }
        }
    }

    fun logMessage(message: String) {
        runOnUiThread {
            Log.d(TAG, message)
            tvLog.text = "${tvLog.text}\n$message"
            // Auto-scroll to bottom
            scrollView.post {
scrollView.fullScroll(ScrollView.FOCUS_DOWN)
            }
        }
    }
}
