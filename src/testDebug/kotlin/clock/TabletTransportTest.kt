package clock.probe

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import com.sun.net.httpserver.HttpsServer
import com.sun.net.httpserver.HttpsConfigurator
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.KeyStore
import java.util.concurrent.ConcurrentLinkedQueue
import javax.net.ssl.*

class TabletTransportTest {
    private val origin = "https://nas.example:8443"
    private val read = "r".repeat(32)
    private val command = "c".repeat(32)

    @Test fun rejectsInsecureOrAmbiguousOrigins() {
        listOf("http://nas.example", "http://127.0.0.1", "https://user@nas.example",
            "https://nas.example/path", "https://nas.example?token=secret", "https://nas.example#fragment",
            "https://nas.example:65536", "https://").forEach {
            assertThrows(IllegalArgumentException::class.java) { ParentApi.https(it, read, command) }
        }
    }

    @Test fun rejectsSharedOrMalformedCredentials() {
        listOf(read, "short", command + "\r\n", command.repeat(5)).forEach {
            assertThrows(IllegalArgumentException::class.java) { ParentApi.https(origin, read, it) }
            assertThrows(IllegalArgumentException::class.java) { ParentApi.https(origin, it, read) }
        }
    }

    @get:Rule val directory = TemporaryFolder()

    @Test fun scopesCredentialsAndRefusesRedirects() {
        val tls = testTls(directory)
        val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.httpsConfigurator = HttpsConfigurator(tls)
        val requests = ConcurrentLinkedQueue<String>()
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            requests.add("${exchange.requestMethod} $path ${exchange.requestHeaders.getFirst("Authorization")}")
            exchange.requestBody.use { it.readBytes() }
            if (path == "/v1/review") {
                exchange.responseHeaders.set("Location", "/v1/offline")
                exchange.sendResponseHeaders(302, -1)
            } else {
                val reply = """{"version":1,"instance":"home","nowMs":1,"revision":0,"current":null,
                    "next":null,"untilMs":5000,"planRevision":0,"slots":[],"status":"applied","appliedRevision":1}"""
                    .toByteArray()
                exchange.sendResponseHeaders(200, reply.size.toLong())
                exchange.responseBody.use { it.write(reply) }
            }
            exchange.close()
        }
        server.start()
        try {
            val local = "https://127.0.0.1:${server.address.port}"
            assertNull(ParentApi.https(local, read, command).review())
            assertTrue(requests.isEmpty())
            val api = ParentApi.https(local, read, command) {
                (it.openConnection(Proxy.NO_PROXY) as HttpsURLConnection).apply { sslSocketFactory = tls.socketFactory }
            }
            assertEquals(1000L, api.readOffline { 1000L }?.received)
            assertNull(api.review())
            assertEquals(Receipt("applied", 1), api.send(Edit("home", "test", 0, "start", "Meal", 5000, false)))
            assertEquals(listOf("GET /v1/offline Bearer $read", "GET /v1/review Bearer $command",
                "POST /v1/commands Bearer $command"), requests.toList())
        } finally {
            server.stop(0)
        }
    }
}

// A throwaway key is trusted only by connections to the disposable test server.
internal fun testTls(directory: TemporaryFolder): SSLContext {
    val file = directory.root.resolve("test.p12")
    val password = "test-only"
    val tool = ProcessBuilder("${System.getProperty("java.home")}/bin/keytool", "-genkeypair",
        "-alias", "local", "-keyalg", "EC", "-dname", "CN=localhost", "-ext", "SAN=ip:127.0.0.1",
        "-keystore", file.path, "-storetype", "PKCS12", "-storepass", password).start()
    check(tool.waitFor() == 0) { tool.errorStream.bufferedReader().readText() }
    val store = KeyStore.getInstance("PKCS12")
    file.inputStream().use { store.load(it, password.toCharArray()) }
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    keys.init(store, password.toCharArray())
    val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    trust.init(store)
    return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, trust.trustManagers, null) }
}
