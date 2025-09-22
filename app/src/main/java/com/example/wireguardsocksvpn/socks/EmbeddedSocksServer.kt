package com.example.wireguardsocksvpn.socks

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal SOCKS5 server (no auth) supporting only TCP CONNECT.
 * This is sufficient for tun2socks TCP forwarding. UDP ASSOCIATE is not supported here.
 */
class EmbeddedSocksServer(
    private val host: InetAddress = InetAddress.getByName("127.0.0.1"),
    private val port: Int = 0, // 0 = ephemeral
    private val maxClients: Int = 64
) {
    companion object { const val TAG = "EmbeddedSocks" }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val acceptExecutor = Executors.newSingleThreadExecutor()
    private val ioExecutor = Executors.newCachedThreadPool()

    @Synchronized
    fun start(): Int {
        if (running.get()) return serverSocket?.localPort ?: -1
        serverSocket = ServerSocket()
        serverSocket!!.reuseAddress = true
        serverSocket!!.bind(InetSocketAddress(host, port))
        running.set(true)
        acceptExecutor.submit { acceptLoop() }
        Log.d(TAG, "SOCKS5 server started on ${serverSocket!!.localPort}")
        return serverSocket!!.localPort
    }

    private fun acceptLoop() {
        try {
            while (running.get()) {
                val client = try { serverSocket?.accept() } catch (e: SocketException) { null } ?: break
                ioExecutor.submit { handleClient(client) }
            }
        } catch (e: Exception) {
            if (running.get()) Log.e(TAG, "Accept loop error: ${e.message}")
        }
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = 0
        client.tcpNoDelay = true
        val input = BufferedInputStream(client.getInputStream())
        val output = BufferedOutputStream(client.getOutputStream())
        try {
            // Greeting: VER, NMETHODS, METHODS...
            val ver = input.read()
            val nMethods = input.read()
            if (ver != 0x05 || nMethods < 1) throw IOException("Invalid SOCKS5 greeting")
            val methods = ByteArray(nMethods)
            input.readNBytes(methods, 0, nMethods)
            // No auth
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()

            // Request: VER, CMD, RSV, ATYP, DST.ADDR, DST.PORT
            val reqVer = input.read()
            val cmd = input.read()
            input.read() // RSV
            val atyp = input.read()
            if (reqVer != 0x05) throw IOException("Invalid request header")

            if (cmd == 0x03) { // UDP ASSOCIATE
                handleUdpAssociate(client, input, output, atyp)
                return
            }
            if (cmd != 0x01) throw IOException("Only CONNECT supported")
            val destHost = when (atyp) {
                0x01 -> { // IPv4
                    val addr = ByteArray(4)
                    input.readNBytes(addr, 0, 4)
                    InetAddress.getByAddress(addr).hostAddress
                }
                0x03 -> { // DOMAIN
                    val len = input.read()
                    val domain = ByteArray(len)
                    input.readNBytes(domain, 0, len)
                    String(domain)
                }
                0x04 -> { // IPv6
                    val addr = ByteArray(16)
                    input.readNBytes(addr, 0, 16)
                    InetAddress.getByAddress(addr).hostAddress
                }
                else -> throw IOException("Unsupported ATYP=$atyp")
            }
            val p1 = input.read()
            val p2 = input.read()
            val destPort = (p1 shl 8) or p2

            val remote = Socket()
            remote.tcpNoDelay = true
            remote.connect(InetSocketAddress(destHost, destPort), 15000)

            // Reply success. BND.ADDR/PORT = local bind of remote socket
            val bindAddr = (remote.localAddress as InetAddress).address
            val bindPort = remote.localPort
            val reply = ArrayList<Byte>(6 + bindAddr.size)
            reply += 0x05
            reply += 0x00
            reply += 0x00
            reply += if (bindAddr.size == 4) 0x01 else 0x04
            bindAddr.forEach { reply += it }
            reply += (bindPort shr 8).toByte()
            reply += (bindPort and 0xFF).toByte()
            output.write(reply.toByteArray())
            output.flush()

            // Bidirectional pipe
            pipe(client.getInputStream(), remote.getOutputStream())
            pipe(remote.getInputStream(), client.getOutputStream())
        } catch (e: Exception) {
            Log.e(TAG, "Client error: ${e.message}")
            try { output.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 0,0,0,0, 0,0)); output.flush() } catch (_: Exception) {}
        } finally {
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun handleUdpAssociate(client: Socket, input: BufferedInputStream, output: BufferedOutputStream, atyp: Int) {
        // For UDP ASSOCIATE, client supplies its preferred address but we just bind a UDP relay on localhost
        val dummyAddr = ByteArray(if (atyp == 0x04) 16 else 4)
        input.readNBytes(dummyAddr, 0, dummyAddr.size)
        val _p1 = input.read(); val _p2 = input.read() // client port (ignored)

        val udpSocket = DatagramSocket(InetSocketAddress("127.0.0.1", 0))
        udpSocket.soTimeout = 0

        // Reply success with our UDP bind address
        val bndAddr = (udpSocket.localAddress as InetAddress).address
        val bndPort = udpSocket.localPort
        val reply = ArrayList<Byte>(6 + bndAddr.size)
        reply += 0x05; reply += 0x00; reply += 0x00; reply += if (bndAddr.size == 4) 0x01 else 0x04
        bndAddr.forEach { reply += it }
        reply += (bndPort shr 8).toByte(); reply += (bndPort and 0xFF).toByte()
        output.write(reply.toByteArray()); output.flush()

        // Keep TCP control connection open while UDP relay runs
        ioExecutor.submit { udpRelayLoop(udpSocket) }
    }

    private fun udpRelayLoop(udpSocket: DatagramSocket) {
        val buf = ByteArray(65535)
        var clientAddr: SocketAddress? = null
        while (running.get()) {
            try {
                val dp = DatagramPacket(buf, buf.size)
                udpSocket.receive(dp)
                val src = dp.socketAddress
                val data = dp.data
                val len = dp.length
                // Determine if from client or from remote destination
                val fromClient = clientAddr == null || src == clientAddr
                if (fromClient) {
                    clientAddr = src
                    // Parse SOCKS5 UDP request header: RSV(2), FRAG(1), ATYP(1), DST.ADDR, DST.PORT, DATA
                    if (len < 10) continue
                    val rsv0 = data[0].toInt() and 0xFF
                    val rsv1 = data[1].toInt() and 0xFF
                    val frag = data[2].toInt() and 0xFF
                    val atyp = data[3].toInt() and 0xFF
                    if (rsv0 != 0 || rsv1 != 0 || frag != 0) continue
                    var offset = 4
                    val dstAddr: InetAddress = when (atyp) {
                        0x01 -> { // IPv4
                            if (len < offset + 4 + 2) continue
                            InetAddress.getByAddress(byteArrayOf(data[offset], data[offset+1], data[offset+2], data[offset+3])).also { offset += 4 }
                        }
                        0x03 -> { // DOMAIN
                            val dlen = data[offset].toInt() and 0xFF; offset += 1
                            if (len < offset + dlen + 2) continue
                            val domain = String(data, offset, dlen); offset += dlen
                            InetAddress.getByName(domain)
                        }
                        0x04 -> { // IPv6
                            if (len < offset + 16 + 2) continue
                            val addr = ByteArray(16) { i -> data[offset + i] }; offset += 16
                            InetAddress.getByAddress(addr)
                        }
                        else -> continue
                    }
                    val dport = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset+1].toInt() and 0xFF); offset += 2
                    val payloadLen = len - offset
                    if (payloadLen <= 0) continue
                    val payload = ByteArray(payloadLen) { i -> data[offset + i] }
                    // Forward to destination
                    val out = DatagramPacket(payload, payload.size, InetSocketAddress(dstAddr, dport))
                    udpSocket.send(out)
                } else {
                    // From remote: wrap in SOCKS5 UDP response header and send to clientAddr
                    val srcInet = (src as InetSocketAddress)
                    val addrBytes = srcInet.address.address
                    val sb = ArrayList<Byte>(6 + addrBytes.size + len)
                    sb += 0x00; sb += 0x00; sb += 0x00
                    sb += if (addrBytes.size == 4) 0x01 else 0x04
                    addrBytes.forEach { sb += it }
                    sb += ((srcInet.port shr 8) and 0xFF).toByte(); sb += (srcInet.port and 0xFF).toByte()
                    // payload
                    for (i in 0 until len) { sb += data[i] }
                    val resp = sb.toByteArray()
                    val out = DatagramPacket(resp, resp.size, clientAddr)
                    udpSocket.send(out)
                }
            } catch (_: Exception) {
                // swallow and continue while running
                if (!running.get()) break
            }
        }
        try { udpSocket.close() } catch (_: Exception) {}
    }

    private fun pipe(input: java.io.InputStream, output: java.io.OutputStream) {
        ioExecutor.submit {
            val buf = ByteArray(64 * 1024)
            try {
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    output.write(buf, 0, r)
                    output.flush()
                }
            } catch (_: Exception) {
            } finally {
                try { output.close() } catch (_: Exception) {}
                try { input.close() } catch (_: Exception) {}
            }
        }
    }

    @Synchronized
    fun stop() {
        if (!running.get()) return
        running.set(false)
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        acceptExecutor.shutdownNow()
        ioExecutor.shutdownNow()
        Log.d(TAG, "SOCKS5 server stopped")
    }
}