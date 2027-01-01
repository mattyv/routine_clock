package clock.probe

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

class PrivateServiceTest {
    @get:Rule val folder = TemporaryFolder()
    private val read = UUID.randomUUID().toString()
    private val write = UUID.randomUUID().toString()

    @Test fun tabletSendsOneCommandWhenTheFirstModelIsUnavailable() {
        val token = UUID.randomUUID().toString()
        val secret = folder.root.resolve("clock.db.voice.token")
        Files.createFile(secret.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        secret.writeText(token)
        folder.root.resolve("clock.db.voice.json").writeText("""{"Enabled":true,"Provider":"codex","Fallback":true}""")
        val calls = ConcurrentLinkedQueue<String>()
        val worker = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        try {
            worker.createContext("/interpret") { answerTimer(it, token, calls) }
            worker.start()
            withPrivateService(worker.address.port) { api, _ ->
                val tablet = PreviewSession(0, folder.root, api = api, adminOrigin = "https://clock.example") { 5000L }
                runBlocking {
                    tablet.refresh(false)
                    assertTrue("NAS voice opt-in missing", tablet.voiceEnabled)
                    val cues = LinkedFinish()
                    val sound = decode(encode(Preferences(options = Options(sound = true, timerMusic = true)))).options
                    assertFalse(cues.update(tablet.childClock(), 5000, sound.sound, false))
                    val reply = tablet.voice("Telly for twenty minutes", tablet.voiceTarget)
                    assertTrue("Unexpected response: $reply", reply.contains("20"))
                    tablet.refresh(false)
                    assertTrue(sound.playsTune())
                    assertTrue("missing start", cues.update(tablet.childClock(), 5000, sound.sound, false))
                    assertEquals(TimerCue.Start, cues.cue)
                    val countdown = requireNotNull(tablet.childClock()?.remainingAt(5000))
                    assertTrue("missing finish", cues.update(tablet.childClock(), 5000 + countdown, sound.sound, false))
                    assertEquals(TimerCue.Finish, cues.cue)
                }
                assertEquals(listOf("codex", "claude"), calls.toList())
                assertEquals("TV time", tablet.mirror?.snapshot?.current?.name)
                assertEquals(1L, tablet.mirror?.snapshot?.revision)
                assertNull(tablet.pending)
            }
        } finally {
            worker.stop(0)
        }
    }

    private fun answerTimer(exchange: HttpExchange, token: String, calls: ConcurrentLinkedQueue<String>) {
        val request = JSONObject(exchange.requestBody.reader().readText())
        val provider = request.getString("provider")
        if (exchange.requestHeaders.getFirst("Authorization") != "Bearer $token" ||
            request.getString("text") != "Telly for twenty minutes") {
            exchange.sendResponseHeaders(400, -1)
        } else {
            calls.add(provider)
            if (provider == "codex") exchange.sendResponseHeaders(503, -1)
            else {
                val reply = """{"action":"start","name":"TV time","minutes":20}""".toByteArray()
                exchange.sendResponseHeaders(200, reply.size.toLong())
                exchange.responseBody.use { it.write(reply) }
            }
        }
        exchange.close()
    }

    private fun withPrivateService(voicePort: Int? = null, test: (ParentApi, HttpsServer) -> Unit) {
        val tls = testTls(folder)
        val proxy = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val service = startService(voicePort)
        try {
            val host = service.inputStream.bufferedReader().readLine().substringAfterLast(" ")
            require(host.matches(Regex("127[.]0[.]0[.]1:[0-9]+")))
            proxy.httpsConfigurator = HttpsConfigurator(tls)
            proxy.createContext("/v1/") { forward(it, host) }
            proxy.start()
            val api = ParentApi.https("https://127.0.0.1:${proxy.address.port}", read, write) {
                (it.openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply { sslSocketFactory = tls.socketFactory }
            }
            test(api, proxy)
        } finally {
            proxy.stop(0)
            service.destroy()
            if (!service.waitFor(5, TimeUnit.SECONDS)) service.destroyForcibly()
        }
    }

    @Test fun privateSessionDownloadsAndRestoresTheWeek() {
        withPrivateService { api, proxy ->
            fun session() = PreviewSession(0, folder.root, boot = 5, api = api) { 5000L }
            val tablet = session()
            val idle = requireNotNull(api.review())
            runBlocking { tablet.refresh(false) }
            assertEquals("Expected authenticated offline schedule", idle.instance, tablet.mirror?.week?.instance)
            assertNull(tablet.review)
            runBlocking { tablet.refresh(true) }
            assertEquals(idle.instance, tablet.review?.instance)
            tablet.newEdit("Cereal", idle.now + 600000, "start", tablet.review)
            runBlocking { tablet.refresh(true); tablet.refresh(false) }
            assertNull(tablet.pending)
            assertEquals("Cereal", api.display()?.current?.name)
            assertEquals("Cereal", tablet.mirror?.snapshot?.current?.name)
            proxy.stop(0)
            val restarted = session()
            runBlocking { restarted.refresh(false) }
            assertEquals("Cereal", restarted.childClock()?.snapshot?.current?.name)
            assertNull(restarted.review)
            restarted.forgetWeek()
            val detached = session()
            runBlocking { detached.refresh(false) }
            assertNull("Disconnected tablet retained its schedule", detached.childClock())
        }
    }

    private fun startService(voicePort: Int?): Process {
        val config = folder.root.resolve("devices")
        Files.createFile(config.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        config.writeText("tablet $read $write\n")
        val command = ProcessBuilder("build/routine-test-server")
        command.environment().apply {
            keys.removeIf { it.startsWith("ROUTINE_") }
            put("ROUTINE_ORIGIN", "https://clock.example")
            put("ROUTINE_PARENTS", "parent@example.invalid")
            put("ROUTINE_DB", folder.root.resolve("clock.db").path)
            put("ROUTINE_TABLETS_FILE", config.path)
            put("ROUTINE_PORT", "0")
            voicePort?.let { put("ROUTINE_VOICE_PORT", it.toString()) }
        }
        return command.redirectError(ProcessBuilder.Redirect.INHERIT).start()
    }

    // Stand in for the private TLS terminator. The Go service handles all application requests.
    private fun forward(exchange: HttpExchange, host: String) {
        val upstream = URL("http://$host${exchange.requestURI.path}").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            upstream.instanceFollowRedirects = false
            upstream.setRequestProperty("Authorization", exchange.requestHeaders.getFirst("Authorization"))
            if (exchange.requestMethod == "POST") {
                upstream.doOutput = true
                upstream.setRequestProperty("Content-Type", "application/json")
                upstream.outputStream.use { exchange.requestBody.copyTo(it) }
            }
            val status = upstream.responseCode
            upstream.getHeaderField("X-Clock-Voice")?.let { exchange.responseHeaders.set("X-Clock-Voice", it) }
            val response = if (status == 200) upstream.inputStream else upstream.errorStream
            val bytes = response.use { it.readBytes() }
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        } finally {
            upstream.disconnect()
            exchange.close()
        }
    }
}
