package com.example.wireguardsocksvpn.tun

import android.util.Log
import java.lang.reflect.Method

/**
 * Reflection-based bridge to a Go Mobile AAR providing go-tun2socks.
 * Expected class: org.gotun2socks.Tun2Socks with static methods:
 *  - int start(int tunFd, String socksHost, int socksPort, boolean enableUdp, String dnsCsv)
 *  - void stop()
 *  - boolean isRunning()
 *  - (optional) void setCallback(Object cb) where cb has methods:
 *      onTun2SocksStarted(), onTun2SocksStopped(), onTun2SocksError(String)
 */
class GoTun2SocksBackend : Tun2SocksBackend {
    companion object { private const val TAG = "GoTun2Socks" }

    private var cls: Class<*>? = null
    private var mStart: Method? = null
    private var mStop: Method? = null
    private var mIsRunning: Method? = null
    private var mSetCallback: Method? = null

    init {
        try {
            cls = Class.forName("org.gotun2socks.Tun2Socks")
            mStart = cls!!.getMethod("start", Int::class.javaPrimitiveType, String::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, String::class.java)
            mStop = cls!!.getMethod("stop")
            mIsRunning = cls!!.getMethod("isRunning")
            // Optional
            mSetCallback = try { cls!!.getMethod("setCallback", Any::class.java) } catch (_: Exception) { null }
        } catch (e: Exception) {
            Log.w(TAG, "Go AAR not available: ${e.message}")
            cls = null
        }
    }

    private fun available(): Boolean = cls != null && mStart != null && mStop != null && mIsRunning != null

    override fun start(
        tunFd: Int,
        socksServer: String,
        socksPort: Int,
        isUdpEnabled: Boolean,
        dnsServers: String,
        callback: Tun2SocksBackend.Callback?
    ): Boolean {
        if (!available()) return false
        try {
            // Try to set callback if available
            if (mSetCallback != null && callback != null) {
                // Create a dynamic callback object with expected methods via anonymous object
                val cb = object {
                    @Suppress("unused") fun onTun2SocksStarted() { callback.onStarted() }
                    @Suppress("unused") fun onTun2SocksStopped() { callback.onStopped() }
                    @Suppress("unused") fun onTun2SocksError(message: String) { callback.onError(message) }
                }
                try { mSetCallback!!.invoke(null, cb) } catch (e: Exception) { Log.w(TAG, "setCallback failed: ${e.message}") }
            }
            val res = mStart!!.invoke(null, tunFd, socksServer, socksPort, isUdpEnabled, dnsServers)
            return when (res) {
                is Int -> res == 0
                is Boolean -> res
                else -> true
            }
        } catch (e: Exception) {
            Log.e(TAG, "start failed: ${e.message}")
            return false
        }
    }

    override fun stop() {
        try { mStop?.invoke(null) } catch (_: Exception) {}
    }

    override fun isRunning(): Boolean {
        return try { (mIsRunning?.invoke(null) as? Boolean) ?: false } catch (e: Exception) { false }
    }
}