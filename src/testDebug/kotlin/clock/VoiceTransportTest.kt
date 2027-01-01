package clock.probe

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import javax.net.ssl.HttpsURLConnection

class VoiceTransportTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyFreshLinkedPollsCanEnableVoiceEvenWhenScheduleIsUnchanged() = withTablet {
        assertFalse(voiceEnabled)
        enabled = null
        refresh(false)
        assertFalse(voiceEnabled)
        enabled = "enabled"
        refresh(false)
        assertTrue(voiceEnabled)
        assertEquals("home", voiceTarget?.instance)
        assertEquals(8L, voiceTarget?.revision)
        assertNull(review)
        val stale = voiceTarget
        revision++
        refresh(false)
        voice("Stop", stale)
        assertTrue(requests.isEmpty())

        enabled = "disabled"
        refresh(false)
        assertFalse(voiceEnabled)
        enabled = "enabled"
        refresh(false)
        assertTrue(voiceEnabled)
        offlineStatus = 503
        refresh(false)
        assertFalse(voiceEnabled)
        voice("Stop", voiceTarget)
        val restored = session()
        restored.refresh(false)
        assertNotNull(restored.mirror)
        assertFalse(restored.voiceEnabled)
        assertTrue(requests.isEmpty())
    }

    @Test fun neverRetargetsSpeechAcrossPlanChangesOrScheduledStarts() = withTablet {
        refresh(false)
        val beforeChange = requireNotNull(voiceTarget)
        planRevision++
        refresh(false)
        voice("Stop", beforeChange)
        assertTrue("Changed plan", requests.isEmpty())
        val beforeStart = requireNotNull(voiceTarget)
        elapsed += 100
        assertEquals("Shoes", mirror?.frameAt(elapsed)?.current?.name)
        voice("Stop", beforeStart)
        assertTrue("Different timer", requests.isEmpty())
    }

    @Test fun onlyVoiceRepliesAllowTimeForBothProviders() = withTablet {
        refresh(false)
        assertEquals(1_500, lastConnection.readTimeout)
        assertEquals("Ten minutes.", voice("Ten minutes for shoes", voiceTarget))
        assertEquals(1_500, lastConnection.connectTimeout)
        assertEquals(50_000, lastConnection.readTimeout)
    }

    @Test fun submitsOnlyTheTranscriptAndReviewedTargetWithTheWriteToken() = withTablet {
        refresh(false)
        val text = "We're leaving in ten minutes!"
        assertEquals("Ten minutes.", voice(text, voiceTarget))
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals("POST", request.method)
        assertEquals("Bearer $write", request.auth)
        assertEquals("application/json", request.type)
        assertEquals(setOf("instance", "expectedRevision", "commandId", "text"), request.body.keys().asSequence().toSet())
        assertEquals("home", request.body.getString("instance"))
        assertEquals(8L, request.body.getLong("expectedRevision"))
        UUID.fromString(request.body.getString("commandId"))
        assertEquals(text, request.body.getString("text"))
        assertNull(pending)
        assertFalse(folder.root.listFiles()!!.filter { it.extension == "json" }.any { it.readText().contains(text) })
    }

    @Test fun refusesInvalidSpeechAndNeverRetriesOrSpeaksErrorBodies() = withTablet {
        refresh(false)
        voice("  ", voiceTarget)
        voice("a".repeat(241), voiceTarget)
        assertTrue(requests.isEmpty())
        reply = """{"version":1,"reply":"private"}"""
        for (status in listOf(302, 401, 409, 503)) {
            voiceStatus = status
            assertFalse(voice("Stop", voiceTarget).contains("private"))
        }
        assertEquals(4, requests.size)
        assertEquals(4, requests.map { it.body.getString("commandId") }.distinct().size)
        voiceStatus = 200
        reply = JSONObject().put("version", 1).put("reply", "x".repeat(201)).toString()
        assertTrue(voice("Stop", voiceTarget).length <= 200)
        reply = """{"version":1,"reply":123}"""
        assertNotEquals("123", voice("Stop", voiceTarget))
        assertNull(pending)
        refresh(false)
        assertEquals(6, requests.size)
    }

    // A disposable HTTPS endpoint captures real requests, with no model or household data.
    private val read = "r".repeat(32)
    private val write = "w".repeat(32)
    private val requests = ConcurrentLinkedQueue<Request>()
    private data class Request(val method: String, val auth: String, val type: String, val body: JSONObject)
    @Volatile private var enabled: String? = "enabled"
    @Volatile private var revision = 8
    @Volatile private var planRevision = 0
    private var elapsed = 10L
    @Volatile private var offlineStatus = 200
    @Volatile private var voiceStatus = 200
    @Volatile private var reply = """{"version":1,"reply":"Ten minutes."}"""
    private lateinit var lastConnection: HttpsURLConnection
    private lateinit var session: () -> PreviewSession

    private fun withTablet(test: suspend PreviewSession.() -> Unit) {
        val tls = testTls(folder)
        val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.httpsConfigurator = HttpsConfigurator(tls)
        server.createContext("/v1/offline") { exchange ->
            enabled?.let { exchange.responseHeaders.set("X-Clock-Voice", it) }
            val body = """{"version":1,"instance":"home","nowMs":1,"revision":$revision,"current":null,
                "next":null,"untilMs":5000,"planRevision":$planRevision,
                "slots":[{"name":"Shoes","startMs":100,"endsMs":2000}]}""".toByteArray()
            exchange.sendResponseHeaders(offlineStatus, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/voice") { exchange ->
            val headers = exchange.requestHeaders
            requests.add(Request(exchange.requestMethod, headers.getFirst("Authorization"),
                headers.getFirst("Content-Type"), JSONObject(exchange.requestBody.reader().readText())))
            val body = reply.toByteArray()
            if (voiceStatus == 302) exchange.responseHeaders.set("Location", "/v1/voice")
            exchange.sendResponseHeaders(voiceStatus, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val origin = "https://127.0.0.1:${server.address.port}"
            val api = ParentApi.https(origin, read, write) {
                (it.openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply {
                    sslSocketFactory = tls.socketFactory
                    lastConnection = this
                }
            }
            session = { PreviewSession(0, folder.root, boot = 7, api = api, adminOrigin = origin) { elapsed } }
            runBlocking { session().test() }
        } finally {
            server.stop(0)
        }
    }
}
