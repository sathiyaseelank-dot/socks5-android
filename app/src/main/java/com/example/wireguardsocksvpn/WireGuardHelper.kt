package com.example.wireguardsocksvpn

import android.content.Context
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream

class WireGuardHelper(private val context: Context) {
    private var vpnInterface: ParcelFileDescriptor? = null

    companion object {
        const val TAG = "WireGuardHelper"
    }

    // Stubbed no-op initializers so the project builds without external WireGuard deps.
    fun initializeWireGuard(): Boolean {
        Log.d(TAG, "initializeWireGuard(): no-op stub")
        return true
    }

    fun startWireGuard(
        serverIp: String,
        serverPort: Int,
        publicKey: String,
        privateKey: String,
        presharedKey: String? = null
    ): Boolean {
        Log.d(TAG, "startWireGuard(): no-op stub for $serverIp:$serverPort")
        return true
    }

    fun stopWireGuard(): Boolean {
        Log.d(TAG, "stopWireGuard(): no-op stub")
        return true
    }

    /**
     * Create our own TUN interface via VpnService for experimentation/testing.
     */
    fun createVpnInterface(vpnServiceInstance: VpnService): ParcelFileDescriptor? {
        return try {
            vpnServiceInstance.Builder()
                .setSession("WireGuard Tunnel")
                .addAddress("10.8.0.2", 24)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .setMtu(1500)
                .establish()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create VPN interface: ${e.message}")
            null
        }
    }

    fun setupTunnelWithCustomInterface(vpnServiceInstance: VpnService): Boolean {
        vpnInterface = createVpnInterface(vpnServiceInstance)
        if (vpnInterface == null) {
            Log.e(TAG, "Failed to create VPN interface")
            return false
        }
        return true
    }

    fun getVpnInput(): FileInputStream? =
        vpnInterface?.let { pfd: ParcelFileDescriptor -> FileInputStream(pfd.fileDescriptor) }

    fun getVpnOutput(): FileOutputStream? =
        vpnInterface?.let { pfd: ParcelFileDescriptor -> FileOutputStream(pfd.fileDescriptor) }

    fun closeVpnInterface() {
        vpnInterface?.close()
        vpnInterface = null
    }
}
