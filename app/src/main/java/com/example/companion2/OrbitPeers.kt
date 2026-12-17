package com.example.companion2

import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

const val PEER_DISCOVERY_PORT = 47802
const val PEER_PORT = 47803

// Discovers other Orbies on the same Wi-Fi and lets them hold short, turn-taking banter.
// Whichever Orbit currently sees you plays both sides (like a telephone call), so the
// conversation follows you if you walk from one Orbit to another.
class OrbitPeers(
    private val settings: Settings,
    private val replies: VoiceSamples,
    private val geminiKey: () -> String,
    private val seesPerson: () -> Boolean,
    private val isBusy: () -> Boolean,
    private val onSpeakStart: (expression: String) -> Unit = {}
) {
    data class Peer(
        val id: String,
        val name: String,
        val voice: String,
        val address: String,
        val port: Int,
        val seesPerson: Boolean,
        val busy: Boolean,
        val lastSeen: Long
    )

    data class Beacon(
        val id: String,
        val name: String,
        val voice: String,
        val port: Int,
        val seesPerson: Boolean,
        val busy: Boolean
    )

    val selfId: String = settings.peerId.ifBlank {
        UUID.randomUUID().toString().also { settings.peerId = it }
    }

    private val peers = ConcurrentHashMap<String, Peer>()
    private val running = AtomicBoolean(false)
    private val chatting = AtomicBoolean(false)
    private val recentTurns = LinkedHashMap<String, Long>(64, 0.75f, true)

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var rxSocket: DatagramSocket? = null
    @Volatile private var listenPort = PEER_PORT
    @Volatile private var lastChatAt = 0L
    @Volatile var status = ""
        private set

    fun start() {
        if (!running.compareAndSet(false, true)) return
        startTcpServer()
        startBeaconReceiver()
        startBeaconSender()
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        runCatching { rxSocket?.close() }
        serverSocket = null
        rxSocket = null
    }

    fun nearby(now: Long = System.currentTimeMillis()): List<Peer> {
        peers.entries.removeIf { now - it.value.lastSeen > STALE_AFTER_MS }
        return peers.values.sortedBy { it.name.lowercase() }
    }

    // Starts a short 2-to-4 turn banter with a nearby Orbit on a background thread.
    // Returns a short status string for Gemini / UI.
    fun chatWith(peerId: String? = null, topic: String = ""): String {
        if (!settings.peersOn) return "Nearby Orbit chat is switched off in settings."
        val key = geminiKey().trim()
        if (key.isBlank()) return "No Gemini key is set up yet."
        val target = nearby().let { list ->
            if (peerId != null) list.firstOrNull { it.id == peerId } else list.firstOrNull { !it.busy } ?: list.firstOrNull()
        } ?: return "No other Orbit is online on the same Wi-Fi right now."

        val now = System.currentTimeMillis()
        if (chatting.get() || now - lastChatAt < MIN_GAP_MS) {
            return "Just finished chatting with ${target.name}; wait a moment before starting another."
        }
        if (!chatting.compareAndSet(false, true)) return "Already chatting."

        thread(name = "orbit-peer-chat") {
            try {
                lastChatAt = System.currentTimeMillis()
                runBanter(key, target, topic.trim())
            } catch (e: Exception) {
                Log.w("Orbit", "Peer chat failed", e)
                status = "Chat with ${target.name} failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                chatting.set(false)
            }
        }
        return "Started a quick chat with ${target.name}."
    }

    private fun runBanter(key: String, initialPeer: Peer, topic: String) {
        // If triggered mid-conversation (e.g. "talk to the other Orbit"), let Orbit finish its handoff first
        val waitUntil = System.currentTimeMillis() + 5_000L
        while (isBusy() && System.currentTimeMillis() < waitUntil && running.get()) {
            Thread.sleep(200)
        }
        val myName = settings.companionName.trim().ifBlank { "Orbit" }
        val convoId = UUID.randomUUID().toString().take(8)
        val history = mutableListOf<String>()
        var peer = initialPeer
        status = "Chatting with ${peer.name}…"

        val openerPrompt = buildString {
            append("You are $myName. ${settings.personality}\n\n")
            append("You are starting a short, friendly, natural banter with another Orbit named ${peer.name} ")
            append("on the same Wi-Fi. ")
            if (topic.isNotEmpty()) append("Topic: $topic. ")
            append("Say ONE short, casual opening line (1 to 2 sentences max, plain spoken words, no emojis or stage directions).")
        }
        val opener = GeminiText.ask(key, openerPrompt)?.trim()?.takeIf { it.isNotEmpty() } ?: return
        history += "$myName: $opener"

        // Speak Turn 0 locally if we should hear it here
        val freshPeer0 = peers[peer.id] ?: peer
        if (shouldPlayLocally(seesPerson(), freshPeer0.seesPerson, isLocalLine = true)) {
            onSpeakStart("happy")
            replies.sayBlocking(key, settings.voice, opener)
        }

        var turn = 1
        while (turn < MAX_TURNS && running.get()) {
            val response = sendTurn(peer, convoId, turn, MAX_TURNS, history, opener) ?: break
            if (!response.optBoolean("ok", false)) break
            val peerReply = response.optString("reply").trim()
            if (peerReply.isEmpty()) break

            val peerName = response.optString("name", peer.name).ifBlank { peer.name }
            val peerVoice = response.optString("voice", peer.voice).ifBlank { peer.voice }
            val peerSees = response.optBoolean("seesPerson", peer.seesPerson)
            history += "$peerName: $peerReply"

            // If we see the user (and the peer doesn't), play the peer's reply here in the peer's voice
            if (shouldPlayLocally(seesPerson(), peerSees, isLocalLine = false)) {
                onSpeakStart("curious")
                replies.sayBlocking(key, peerVoice, peerReply)
            }

            turn++
            if (turn >= MAX_TURNS || !running.get()) break

            // Our short follow-up
            val followPrompt = buildString {
                append("You are $myName. ${settings.personality}\n\n")
                append("You are mid-banter with another Orbit named $peerName.\n")
                append("Conversation so far:\n")
                history.forEach { append("- $it\n") }
                append("\nReply with ONE short, playful follow-up (1 to 2 sentences, plain spoken words).")
            }
            val follow = GeminiText.ask(key, followPrompt)?.trim()?.takeIf { it.isNotEmpty() } ?: break
            history += "$myName: $follow"

            val freshPeer = peers[peer.id] ?: peer
            if (shouldPlayLocally(seesPerson(), freshPeer.seesPerson, isLocalLine = true)) {
                onSpeakStart("happy")
                replies.sayBlocking(key, settings.voice, follow)
            }

            // Let peer have the closing quip on turn 3
            val closing = sendTurn(freshPeer, convoId, turn + 1, MAX_TURNS, history, follow) ?: break
            if (closing.optBoolean("ok", false)) {
                val closeReply = closing.optString("reply").trim()
                val closeVoice = closing.optString("voice", peerVoice).ifBlank { peerVoice }
                val closeSees = closing.optBoolean("seesPerson", freshPeer.seesPerson)
                if (closeReply.isNotEmpty() && shouldPlayLocally(seesPerson(), closeSees, isLocalLine = false)) {
                    onSpeakStart("content")
                    replies.sayBlocking(key, closeVoice, closeReply)
                }
            }
            break
        }
        status = "Chatted with ${peer.name}"
    }

    private fun sendTurn(
        peer: Peer,
        convoId: String,
        turn: Int,
        maxTurns: Int,
        history: List<String>,
        lastLine: String
    ): JSONObject? {
        val payload = JSONObject()
            .put("type", "line")
            .put("fromId", selfId)
            .put("fromName", settings.companionName.trim().ifBlank { "Orbit" })
            .put("fromVoice", settings.voice)
            .put("seesPerson", seesPerson())
            .put("convoId", convoId)
            .put("turn", turn)
            .put("maxTurns", maxTurns)
            .put("history", JSONArray(history))
            .put("text", lastLine)

        return try {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(peer.address, peer.port), 4_000)
                sock.soTimeout = 25_000
                val out = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
                out.write(payload.toString())
                out.newLine()
                out.flush()
                val input = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                val line = input.readLine() ?: return null
                JSONObject(line)
            }
        } catch (e: Exception) {
            Log.w("Orbit", "Peer TCP send failed to ${peer.name} (${peer.address}:${peer.port})", e)
            null
        }
    }

    private fun startTcpServer() {
        thread(name = "orbit-peer-tcp", isDaemon = true) {
            val server = try {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PEER_PORT))
                }
            } catch (_: Exception) {
                runCatching { ServerSocket(0) }.getOrNull()
            } ?: return@thread

            serverSocket = server
            listenPort = server.localPort
            while (running.get()) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    if (!running.get()) break
                    continue
                }
                thread(name = "orbit-peer-conn", isDaemon = true) {
                    handleIncoming(client)
                }
            }
        }
    }

    private fun handleIncoming(client: Socket) {
        try {
            client.soTimeout = 10_000
            val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))
            val raw = reader.readLine() ?: return
            val req = JSONObject(raw)
            val resp = processIncoming(req)
            writer.write(resp.toString())
            writer.newLine()
            writer.flush()
        } catch (e: Exception) {
            Log.w("Orbit", "Peer incoming error", e)
        } finally {
            runCatching { client.close() }
        }
    }

    private fun processIncoming(req: JSONObject): JSONObject {
        if (!settings.peersOn || isBusy()) {
            return JSONObject().put("ok", false).put("reason", "busy")
        }
        val fromId = req.optString("fromId")
        if (fromId.isBlank() || fromId == selfId) {
            return JSONObject().put("ok", false).put("reason", "invalid_peer")
        }
        val convoId = req.optString("convoId")
        val turn = req.optInt("turn", -1)
        val maxTurns = req.optInt("maxTurns", MAX_TURNS).coerceIn(1, MAX_TURNS)
        if (!acceptTurn(convoId, turn, maxTurns)) {
            return JSONObject().put("ok", false).put("reason", "turn_rejected")
        }

        val key = geminiKey().trim()
        if (key.isBlank()) return JSONObject().put("ok", false).put("reason", "no_key")

        val myName = settings.companionName.trim().ifBlank { "Orbit" }
        val fromName = req.optString("fromName", "Orbit").ifBlank { "Orbit" }
        val peerSees = req.optBoolean("seesPerson", false)
        val historyArr = req.optJSONArray("history") ?: JSONArray()
        val prompt = buildString {
            append("You are $myName. ${settings.personality}\n\n")
            append("Another Orbit on your Wi-Fi named $fromName is chatting with you.\n")
            if (historyArr.length() > 0) {
                append("Conversation so far:\n")
                for (i in 0 until historyArr.length()) {
                    append("- ${historyArr.optString(i)}\n")
                }
            }
            append("\nReply in character with ONE short, natural line (1 to 2 sentences, plain spoken words, no emojis or stage directions).")
        }
        val reply = GeminiText.ask(key, prompt)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return JSONObject().put("ok", false).put("reason", "empty_reply")

        val iSee = seesPerson()
        if (shouldPlayLocally(iSee, peerSees, isLocalLine = true)) {
            onSpeakStart("happy")
            replies.sayBlocking(key, settings.voice, reply)
        }

        return JSONObject()
            .put("ok", true)
            .put("name", myName)
            .put("voice", settings.voice)
            .put("seesPerson", iSee)
            .put("reply", reply)
    }

    @Synchronized
    private fun acceptTurn(convoId: String, turn: Int, maxTurns: Int): Boolean {
        if (convoId.isBlank() || turn < 0 || turn >= maxTurns) return false
        val key = "$convoId:$turn"
        if (recentTurns.containsKey(key)) return false
        recentTurns[key] = System.currentTimeMillis()
        while (recentTurns.size > 64) {
            val eldest = recentTurns.keys.firstOrNull() ?: break
            recentTurns.remove(eldest)
        }
        return true
    }

    private fun startBeaconReceiver() {
        thread(name = "orbit-peer-rx", isDaemon = true) {
            val sock = try {
                DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(PEER_DISCOVERY_PORT))
                }
            } catch (e: Exception) {
                Log.w("Orbit", "Couldn't open peer discovery socket", e)
                return@thread
            }
            rxSocket = sock
            val buf = ByteArray(1024)
            while (running.get()) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    sock.receive(packet)
                    val json = String(packet.data, packet.offset, packet.length, StandardCharsets.UTF_8)
                    val beacon = parseBeacon(json, selfId) ?: continue
                    val addr = packet.address.hostAddress ?: continue
                    peers[beacon.id] = Peer(
                        id = beacon.id,
                        name = beacon.name,
                        voice = beacon.voice,
                        address = addr,
                        port = beacon.port,
                        seesPerson = beacon.seesPerson,
                        busy = beacon.busy,
                        lastSeen = System.currentTimeMillis()
                    )
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    private fun startBeaconSender() {
        thread(name = "orbit-peer-tx", isDaemon = true) {
            while (running.get()) {
                if (settings.peersOn) {
                    val payload = encodeBeacon(
                        Beacon(
                            id = selfId,
                            name = settings.companionName.trim().ifBlank { "Orbit" },
                            voice = settings.voice,
                            port = listenPort,
                            seesPerson = seesPerson(),
                            busy = isBusy()
                        )
                    ).toByteArray(StandardCharsets.UTF_8)
                    sendBroadcast(payload)
                }
                try {
                    Thread.sleep(BEACON_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
    }

    private fun sendBroadcast(payload: ByteArray) {
        try {
            DatagramSocket().use { sock ->
                sock.broadcast = true
                val targets = mutableSetOf(InetAddress.getByName("255.255.255.255"))
                runCatching {
                    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                        .filter { it.isUp && !it.isLoopback }
                        .flatMap { it.interfaceAddresses }
                        .mapNotNull { it.broadcast }
                        .forEach { targets.add(it) }
                }
                for (target in targets) {
                    runCatching {
                        sock.send(DatagramPacket(payload, payload.size, target, PEER_DISCOVERY_PORT))
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("Orbit", "Peer beacon send failed", e)
        }
    }

    companion object {
        const val MAX_TURNS = 4
        const val STALE_AFTER_MS = 15_000L
        const val BEACON_INTERVAL_MS = 4_000L
        const val MIN_GAP_MS = 15_000L

        fun encodeBeacon(b: Beacon): String = JSONObject()
            .put("v", 1)
            .put("id", b.id)
            .put("name", b.name)
            .put("voice", b.voice)
            .put("port", b.port)
            .put("seesPerson", b.seesPerson)
            .put("busy", b.busy)
            .toString()

        fun parseBeacon(json: String, selfId: String): Beacon? = try {
            val obj = JSONObject(json)
            val id = obj.optString("id")
            val port = obj.optInt("port", 0)
            if (id.isBlank() || id == selfId || port !in 1..65535) null
            else Beacon(
                id = id,
                name = obj.optString("name", "Orbit").ifBlank { "Orbit" },
                voice = obj.optString("voice", "Puck").ifBlank { "Puck" },
                port = port,
                seesPerson = obj.optBoolean("seesPerson", false),
                busy = obj.optBoolean("busy", false)
            )
        } catch (_: Exception) {
            null
        }

        // Decides whether this Orbit should speak a turn out loud:
        // - If this Orbit sees you, it plays BOTH sides (in each Orbit's voice) like a telephone call.
        // - If the other Orbit sees you (and this one doesn't), stay quiet so it plays over there.
        // - If neither sees you, each Orbit plays only its own lines.
        fun shouldPlayLocally(localSees: Boolean, peerSees: Boolean, isLocalLine: Boolean): Boolean = when {
            localSees -> true
            peerSees -> false
            else -> isLocalLine
        }

        // Labels peers in Nearby Orbies; if a peer shares a name with this Orbit or another peer,
        // adds its voice and IP tail so you can tell them apart (e.g. "Orbit (Puck, .42)").
        fun displayNames(peers: List<Peer>, selfName: String): Map<String, String> {
            val counts = mutableMapOf<String, Int>()
            val selfKey = selfName.trim().lowercase()
            if (selfKey.isNotEmpty()) counts[selfKey] = 1
            peers.forEach { p ->
                val k = p.name.trim().lowercase()
                counts[k] = (counts[k] ?: 0) + 1
            }
            return peers.associate { p ->
                val k = p.name.trim().lowercase()
                val label = if ((counts[k] ?: 0) > 1) {
                    val tail = p.address.substringAfterLast('.', p.address)
                    "${p.name} (${p.voice}, .$tail)"
                } else {
                    p.name
                }
                p.id to label
            }
        }
    }
}
