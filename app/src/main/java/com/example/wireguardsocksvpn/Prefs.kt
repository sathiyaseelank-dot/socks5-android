package com.example.wireguardsocksvpn

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val FILE = "app_prefs"
    private const val KEY_SOCKS_PORT = "socks_port"
    private const val KEY_WG_PRIVATE = "wg_private_key"
    private const val KEY_WG_PEERS = "wg_peers"
    private const val KEY_WG_LISTEN_PORT = "wg_listen_port"

    private fun sp(ctx: Context): SharedPreferences = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getSocksPort(ctx: Context): Int = sp(ctx).getInt(KEY_SOCKS_PORT, 0)
    fun setSocksPort(ctx: Context, port: Int) { sp(ctx).edit().putInt(KEY_SOCKS_PORT, port).apply() }

    fun getWgPrivateKey(ctx: Context): String = sp(ctx).getString(KEY_WG_PRIVATE, "") ?: ""
    fun setWgPrivateKey(ctx: Context, v: String) { sp(ctx).edit().putString(KEY_WG_PRIVATE, v).apply() }

    fun getWgListenPort(ctx: Context): Int = sp(ctx).getInt(KEY_WG_LISTEN_PORT, 51820)
    fun setWgListenPort(ctx: Context, port: Int) { sp(ctx).edit().putInt(KEY_WG_LISTEN_PORT, port).apply() }

    // Peers format: each line "pubKey,allowedIps" where allowedIps can be comma-separated CIDRs
    fun getWgPeersRaw(ctx: Context): String = sp(ctx).getString(KEY_WG_PEERS, "") ?: ""
    fun setWgPeersRaw(ctx: Context, v: String) { sp(ctx).edit().putString(KEY_WG_PEERS, v).apply() }

    data class Peer(val publicKey: String, val allowedIps: List<String>)

    fun parsePeers(raw: String): List<Peer> = raw.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val parts = line.split(',').map { it.trim() }
            if (parts.isEmpty()) return@mapNotNull null
            val pub = parts[0]
            val ips = if (parts.size > 1) parts.drop(1).flatMap { it.split(' ').map { s -> s.trim() }.filter { s -> s.isNotEmpty() } } else emptyList()
            Peer(pub, ips)
        }
}