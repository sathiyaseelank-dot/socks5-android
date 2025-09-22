package com.example.wireguardsocksvpn.tun

import com.example.wireguardsocksvpn.Tun2SocksController

class JniTun2SocksBackend : Tun2SocksBackend {
    private val controller = Tun2SocksController()

    override fun start(
        tunFd: Int,
        socksServer: String,
        socksPort: Int,
        isUdpEnabled: Boolean,
        dnsServers: String,
        callback: Tun2SocksBackend.Callback?
    ): Boolean {
        val cb = if (callback != null) object : Tun2SocksController.JniCallback {
            override fun onTun2SocksStarted() { callback.onStarted() }
            override fun onTun2SocksStopped() { callback.onStopped() }
            override fun onTun2SocksError(message: String) { callback.onError(message) }
        } else null
        return controller.start(tunFd, socksServer, socksPort, isUdpEnabled, dnsServers, cb)
    }

    override fun stop() { controller.stop() }
    override fun isRunning(): Boolean = controller.isNativeRunning()
}