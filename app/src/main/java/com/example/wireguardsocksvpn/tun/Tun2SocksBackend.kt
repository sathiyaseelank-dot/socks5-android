package com.example.wireguardsocksvpn.tun

interface Tun2SocksBackend {
    interface Callback {
        fun onStarted()
        fun onStopped()
        fun onError(message: String)
    }

    fun start(
        tunFd: Int,
        socksServer: String,
        socksPort: Int,
        isUdpEnabled: Boolean,
        dnsServers: String,
        callback: Callback? = null
    ): Boolean

    fun stop()
    fun isRunning(): Boolean
}