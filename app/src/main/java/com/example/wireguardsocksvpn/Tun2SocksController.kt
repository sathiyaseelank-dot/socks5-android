package com.example.wireguardsocksvpn

import android.util.Log

class Tun2SocksController {
    companion object {
        const val TAG = "Tun2Socks"

        // Load native library
        init {
            System.loadLibrary("tun2socks_jni")
        }
    }

    // Native methods
    external fun startTun2Socks(
        tunFd: Int,
        socksServer: String,
        socksPort: Int,
        isUdpEnabled: Boolean,
        dnsServers: String
    ): Int

    external fun stopTun2Socks()
    external fun isRunning(): Boolean

    // JNI callbacks to Java
    external fun setJniCallback(callback: JniCallback)

    private var isNativeRunning = false

    interface JniCallback {
        fun onTun2SocksStarted()
        fun onTun2SocksStopped()
        fun onTun2SocksError(message: String)
    }

    fun start(
        tunFd: Int,
        socksServer: String = "127.0.0.1",
        socksPort: Int = 1080,
        isUdpEnabled: Boolean = true,
        dnsServers: String = "8.8.8.8,8.8.4.4",
        callback: JniCallback? = null
    ): Boolean {
        return try {
            callback?.let { setJniCallback(it) }
            val result = startTun2Socks(tunFd, socksServer, socksPort, isUdpEnabled, dnsServers)
            if (result == 0) {
                isNativeRunning = true
                callback?.onTun2SocksStarted()
                true
            } else {
                callback?.onTun2SocksError("Failed to start tun2socks, error code: $result")
                false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error starting tun2socks: ${e.message}")
            callback?.onTun2SocksError(e.message ?: "Unknown error")
            false
        }
    }

    fun stop(callback: JniCallback? = null) {
        try {
            callback?.let { setJniCallback(it) }
            stopTun2Socks()
            isNativeRunning = false
            callback?.onTun2SocksStopped()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping tun2socks: ${e.message}")
            callback?.onTun2SocksError(e.message ?: "Unknown error")
        }
    }

    fun isNativeRunning(): Boolean = isNativeRunning

}