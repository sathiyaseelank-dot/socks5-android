package com.example.wireguardsocksvpn.wg

interface WireGuardServerEngine {
    data class Peer(val publicKey: String, val allowedIps: List<String>)
    data class Config(
        val privateKey: String,
        val listenPort: Int,
        val peers: List<Peer>
    )

    fun start(config: Config): Boolean
    fun stop()
    fun isRunning(): Boolean
}