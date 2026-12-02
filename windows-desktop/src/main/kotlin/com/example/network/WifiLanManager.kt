package com.example.network

import com.example.game.BallGroup
import com.example.game.PlayerInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

sealed interface LanMessage {
    data class LobbyUpdated(val players: List<PlayerInfo>) : LanMessage
    data class GameStarted(val players: List<PlayerInfo>, val ballsData: String) : LanMessage
    data class StateFrame(val ballsData: String) : LanMessage
    data class AimSync(val angleRad: Float, val pullback: Float) : LanMessage
    data class MetaSync(
        val currentTurnIndex: Int,
        val phaseName: String,
        val bannerText: String,
        val players: List<PlayerInfo>
    ) : LanMessage
    data class SoundEvent(val type: String, val intensity: Float) : LanMessage
    data class GameOver(val winnerId: Int, val winnerName: String, val reason: String) : LanMessage
    data class ClientAim(val playerId: Int, val angleRad: Float, val pullback: Float) : LanMessage
    data class ClientShoot(
        val playerId: Int,
        val angleRad: Float,
        val power: Float,
        val spinX: Float,
        val spinY: Float
    ) : LanMessage
    data class ClientPlaceCueBall(val playerId: Int, val x: Float, val z: Float) : LanMessage
    data class Disconnected(val reason: String) : LanMessage
}

data class LobbyNetworkState(
    val isHosting: Boolean = false,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val hostIpAddress: String = "",
    val isNetworkActive: Boolean = false,
    val localPlayerId: Int = 0,
    val players: List<PlayerInfo> = emptyList(),
    val statusText: String = "",
    val errorText: String? = null
)

class WifiLanManager {

    companion object {
        const val PORT = 8989
        const val MAX_PLAYERS = 6
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _lobbyState = MutableStateFlow(LobbyNetworkState())
    val lobbyState: StateFlow<LobbyNetworkState> = _lobbyState.asStateFlow()

    private val _messages = MutableSharedFlow<LanMessage>(extraBufferCapacity = 64)
    val messages: SharedFlow<LanMessage> = _messages.asSharedFlow()

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var clientSocket: Socket? = null
    private var clientWriter: BufferedWriter? = null
    private var clientReadJob: Job? = null

    private data class RemoteClient(
        val playerId: Int,
        val name: String,
        val socket: Socket,
        val writer: BufferedWriter
    )

    private val remoteClients = CopyOnWriteArrayList<RemoteClient>()
    private var nextPlayerId = 1

    fun detectLocalNetworkIp(): Pair<Boolean, String> {
        val candidates = mutableListOf<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val ifaceName = (iface.name + " " + iface.displayName).lowercase()
                val isVirtual = ifaceName.contains("virtual") ||
                    ifaceName.contains("vmware") ||
                    ifaceName.contains("vbox") ||
                    ifaceName.contains("hyper-v") ||
                    ifaceName.contains("vethernet") ||
                    ifaceName.contains("wsl") ||
                    ifaceName.contains("docker") ||
                    ifaceName.contains("bluetooth") ||
                    ifaceName.contains("npcap") ||
                    ifaceName.contains("tailscale") ||
                    ifaceName.contains("tap") ||
                    ifaceName.contains("tun")
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val priority = when {
                            isVirtual -> 5
                            ip.startsWith("192.168.137.") -> 0 // Windows Mobile Hotspot
                            ifaceName.contains("wi-fi") || ifaceName.contains("wifi") ||
                                ifaceName.contains("wlan") || ifaceName.contains("wireless") -> 1
                            ifaceName.contains("eth") || ifaceName.contains("realtek") ||
                                ifaceName.contains("intel") -> 2
                            else -> 3
                        }
                        candidates.add(priority to ip)
                    }
                }
            }
        }
        val best = candidates.minByOrNull { it.first }?.second
        return if (best != null) true to best else false to ""
    }

    fun startHostServer(hostName: String) {
        stopAll()
        val (active, ip) = detectLocalNetworkIp()
        if (!active || ip.isBlank()) {
            _lobbyState.value = LobbyNetworkState(
                isHosting = true,
                isNetworkActive = false,
                hostIpAddress = "",
                players = listOf(PlayerInfo(id = 0, name = hostName, isHost = true)),
                statusText = "Hotspot yoki Wi-Fi yoqilmagan",
                errorText = "Host boʻlish uchun kompyuterda Wi-Fi yoki Mobile Hotspot ni yoqing."
            )
            return
        }

        val hostPlayer = PlayerInfo(id = 0, name = hostName, isHost = true)
        nextPlayerId = 1
        _lobbyState.value = LobbyNetworkState(
            isHosting = true,
            isConnected = true,
            isNetworkActive = true,
            hostIpAddress = ip,
            localPlayerId = 0,
            players = listOf(hostPlayer),
            statusText = "Boshqa telefon va kompyuterlar IP manzil orqali ulanishi mumkin (2–6 kishi)",
            errorText = null
        )

        acceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(PORT)
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val socket = ss.accept()
                    socket.tcpNoDelay = true
                    handleIncomingClient(socket, hostName)
                }
            }.onFailure { e ->
                if (isActive) {
                    _lobbyState.value = _lobbyState.value.copy(
                        errorText = "Server xatosi: ${e.localizedMessage ?: "port band"}"
                    )
                }
            }
        }
    }

    private fun handleIncomingClient(socket: Socket, hostName: String) {
        scope.launch {
            var registeredClient: RemoteClient? = null
            runCatching {
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))

                val helloLine = reader.readLine() ?: return@runCatching
                if (!helloLine.startsWith("HELLO|")) {
                    socket.close()
                    return@runCatching
                }
                val clientName = helloLine.removePrefix("HELLO|").trim().take(20).ifBlank { "Oʻyinchi" }

                if (1 + remoteClients.size >= MAX_PLAYERS) {
                    writer.write("FULL\n")
                    writer.flush()
                    socket.close()
                    return@runCatching
                }

                val assignedId = nextPlayerId++
                val client = RemoteClient(assignedId, clientName, socket, writer)
                registeredClient = client
                remoteClients.add(client)

                writer.write("WELCOME|$assignedId\n")
                writer.flush()

                broadcastLobbyPlayers(hostName)

                while (isActive && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    parseHostIncoming(assignedId, line)
                }
            }
            registeredClient?.let { client ->
                remoteClients.remove(client)
                runCatching { client.socket.close() }
                broadcastLobbyPlayers(hostName)
            }
        }
    }

    private fun broadcastLobbyPlayers(hostName: String) {
        val allPlayers = buildList {
            add(PlayerInfo(id = 0, name = hostName, isHost = true))
            remoteClients.forEach { add(PlayerInfo(id = it.playerId, name = it.name, isHost = false)) }
        }
        _lobbyState.value = _lobbyState.value.copy(players = allPlayers)
        _messages.tryEmit(LanMessage.LobbyUpdated(allPlayers))
        broadcastRawToClients("LOBBY|${encodePlayers(allPlayers)}")
    }

    fun connectToHost(ipInput: String, deviceName: String) {
        stopAll()
        val cleanIp = ipInput.trim()
        if (cleanIp.isBlank()) {
            _lobbyState.value = LobbyNetworkState(errorText = "IP manzilni kiriting")
            return
        }

        _lobbyState.value = LobbyNetworkState(
            isConnecting = true,
            hostIpAddress = cleanIp,
            statusText = "Ulanmoqda..."
        )

        clientReadJob = scope.launch {
            runCatching {
                val socket = Socket()
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(cleanIp, PORT), 5000)
                clientSocket = socket

                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
                clientWriter = writer

                writer.write("HELLO|$deviceName\n")
                writer.flush()

                val firstLine = reader.readLine() ?: throw IllegalStateException("Javob kelmadi")
                if (firstLine == "FULL") {
                    socket.close()
                    _lobbyState.value = LobbyNetworkState(
                        errorText = "Xona toʻlgan (maksimum 6 kishi)"
                    )
                    return@launch
                }
                if (!firstLine.startsWith("WELCOME|")) {
                    socket.close()
                    _lobbyState.value = LobbyNetworkState(errorText = "Notoʻgʻri host javobi")
                    return@launch
                }

                val myId = firstLine.removePrefix("WELCOME|").toIntOrNull() ?: 1
                _lobbyState.value = LobbyNetworkState(
                    isHosting = false,
                    isConnected = true,
                    isConnecting = false,
                    hostIpAddress = cleanIp,
                    localPlayerId = myId,
                    statusText = "Kirildi! Host oʻyinni boshlashini kuting...",
                    errorText = null
                )

                while (isActive && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    parseClientIncoming(line)
                }
                _messages.tryEmit(LanMessage.Disconnected("Host bilan aloqa uzildi"))
            }.onFailure {
                _lobbyState.value = LobbyNetworkState(
                    isConnecting = false,
                    isConnected = false,
                    errorText = "Ulanib boʻlmadi. IP manzilni va bir xil Wi-Fi/Hotspot tarmogʻini tekshiring."
                )
            }
        }
    }

    fun hostBroadcastStart(players: List<PlayerInfo>, ballsData: String) {
        broadcastRawToClients("START|${encodePlayers(players)}#$ballsData")
    }

    fun hostBroadcastState(ballsData: String) {
        broadcastRawToClients("STATE|$ballsData")
    }

    fun hostBroadcastAim(angleRad: Float, pullback: Float) {
        broadcastRawToClients("AIM|$angleRad|$pullback")
    }

    fun hostBroadcastMeta(turnIdx: Int, phaseName: String, banner: String, players: List<PlayerInfo>) {
        val safeBanner = banner.replace("|", " ").replace("\n", " ")
        broadcastRawToClients("META|$turnIdx|$phaseName|$safeBanner|${encodePlayers(players)}")
    }

    fun hostBroadcastSound(type: String, intensity: Float) {
        broadcastRawToClients("SOUND|$type|$intensity")
    }

    fun hostBroadcastGameOver(winnerId: Int, winnerName: String, reason: String) {
        val safeReason = reason.replace("|", " ")
        broadcastRawToClients("GAMEOVER|$winnerId|$winnerName|$safeReason")
    }

    fun clientSendAim(angleRad: Float, pullback: Float) {
        sendToHost("CAIM|$angleRad|$pullback")
    }

    fun clientSendShoot(angleRad: Float, power: Float, spinX: Float, spinY: Float) {
        sendToHost("CSHOOT|$angleRad|$power|$spinX|$spinY")
    }

    fun clientSendPlaceCueBall(x: Float, z: Float) {
        sendToHost("CPLACE|$x|$z")
    }

    private fun broadcastRawToClients(line: String) {
        scope.launch {
            val payload = "$line\n"
            for (c in remoteClients) {
                runCatching {
                    synchronized(c.writer) {
                        c.writer.write(payload)
                        c.writer.flush()
                    }
                }
            }
        }
    }

    private fun sendToHost(line: String) {
        val w = clientWriter ?: return
        scope.launch {
            runCatching {
                synchronized(w) {
                    w.write("$line\n")
                    w.flush()
                }
            }
        }
    }

    private fun parseHostIncoming(senderId: Int, line: String) {
        val parts = line.split('|')
        when (parts.firstOrNull()) {
            "CAIM" -> if (parts.size >= 3) {
                _messages.tryEmit(
                    LanMessage.ClientAim(
                        senderId,
                        parts[1].toFloatOrNull() ?: 0f,
                        parts[2].toFloatOrNull() ?: 0f
                    )
                )
            }
            "CSHOOT" -> if (parts.size >= 5) {
                _messages.tryEmit(
                    LanMessage.ClientShoot(
                        senderId,
                        parts[1].toFloatOrNull() ?: 0f,
                        parts[2].toFloatOrNull() ?: 0.5f,
                        parts[3].toFloatOrNull() ?: 0f,
                        parts[4].toFloatOrNull() ?: 0f
                    )
                )
            }
            "CPLACE" -> if (parts.size >= 3) {
                _messages.tryEmit(
                    LanMessage.ClientPlaceCueBall(
                        senderId,
                        parts[1].toFloatOrNull() ?: 0f,
                        parts[2].toFloatOrNull() ?: 0f
                    )
                )
            }
        }
    }

    private fun parseClientIncoming(line: String) {
        when {
            line.startsWith("LOBBY|") -> {
                val list = decodePlayers(line.removePrefix("LOBBY|"))
                _lobbyState.value = _lobbyState.value.copy(players = list)
                _messages.tryEmit(LanMessage.LobbyUpdated(list))
            }
            line.startsWith("START|") -> {
                val payload = line.removePrefix("START|")
                val sep = payload.indexOf('#')
                if (sep > 0) {
                    val players = decodePlayers(payload.substring(0, sep))
                    val balls = payload.substring(sep + 1)
                    _messages.tryEmit(LanMessage.GameStarted(players, balls))
                }
            }
            line.startsWith("STATE|") -> {
                _messages.tryEmit(LanMessage.StateFrame(line.removePrefix("STATE|")))
            }
            line.startsWith("AIM|") -> {
                val p = line.split('|')
                if (p.size >= 3) {
                    _messages.tryEmit(
                        LanMessage.AimSync(
                            p[1].toFloatOrNull() ?: 0f,
                            p[2].toFloatOrNull() ?: 0f
                        )
                    )
                }
            }
            line.startsWith("META|") -> {
                val p = line.split('|', limit = 5)
                if (p.size >= 5) {
                    _messages.tryEmit(
                        LanMessage.MetaSync(
                            currentTurnIndex = p[1].toIntOrNull() ?: 0,
                            phaseName = p[2],
                            bannerText = p[3],
                            players = decodePlayers(p[4])
                        )
                    )
                }
            }
            line.startsWith("SOUND|") -> {
                val p = line.split('|')
                if (p.size >= 3) {
                    _messages.tryEmit(
                        LanMessage.SoundEvent(p[1], p[2].toFloatOrNull() ?: 0.5f)
                    )
                }
            }
            line.startsWith("GAMEOVER|") -> {
                val p = line.split('|', limit = 4)
                if (p.size >= 4) {
                    _messages.tryEmit(
                        LanMessage.GameOver(
                            p[1].toIntOrNull() ?: 0,
                            p[2],
                            p[3]
                        )
                    )
                }
            }
        }
    }

    private fun encodePlayers(players: List<PlayerInfo>): String {
        return players.joinToString(";") { p ->
            val safeName = p.name.replace(";", " ").replace(":", " ").replace("|", " ")
            "${p.id}:$safeName:${if (p.isHost) 1 else 0}:${p.score}:${p.group.name}:${p.pocketedCount}"
        }
    }

    private fun decodePlayers(raw: String): List<PlayerInfo> {
        if (raw.isBlank()) return emptyList()
        return raw.split(';').mapNotNull { entry ->
            val f = entry.split(':')
            if (f.size < 6) return@mapNotNull null
            PlayerInfo(
                id = f[0].toIntOrNull() ?: 0,
                name = f[1],
                isHost = f[2] == "1",
                score = f[3].toIntOrNull() ?: 0,
                group = runCatching { BallGroup.valueOf(f[4]) }.getOrDefault(BallGroup.NONE),
                pocketedCount = f[5].toIntOrNull() ?: 0
            )
        }
    }

    fun stopAll() {
        acceptJob?.cancel()
        acceptJob = null
        clientReadJob?.cancel()
        clientReadJob = null

        remoteClients.forEach { runCatching { it.socket.close() } }
        remoteClients.clear()

        runCatching { serverSocket?.close() }
        serverSocket = null

        runCatching { clientSocket?.close() }
        clientSocket = null
        clientWriter = null

        _lobbyState.value = LobbyNetworkState()
    }
}
