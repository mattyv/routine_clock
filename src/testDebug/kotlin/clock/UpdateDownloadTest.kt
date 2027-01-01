package clock.probe

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.io.IOException

class UpdateDownloadTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun downloadsAndVerifiesRelease() {
        val bytes = "test apk".toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/update") { exchange ->
            assertEquals("Bearer local-preview-only", exchange.requestHeaders.getFirst("Authorization"))
            val reply = if (exchange.requestURI.path.endsWith(".apk")) bytes else
                """{"versionCode":3,"sha256":"$hash","size":${bytes.size}}""".toByteArray()
            exchange.responseHeaders.set("Content-Type", if (exchange.requestURI.path.endsWith(".apk")) "application/vnd.android.package-archive" else "application/json")
            exchange.sendResponseHeaders(200, reply.size.toLong())
            exchange.responseBody.use { it.write(reply) }
        }
        server.start()
        try {
            val api = ParentApi(server.address.port)
            val update = api.updateInfo()!!
            assertEquals(TabletUpdate(3, hash, bytes.size.toLong()), update)
            assertArrayEquals(bytes, api.downloadUpdate(update, directory.root).readBytes())
        } finally { server.stop(0) }
    }
    @Test fun rejectsInvalidResponsesAndCleansUp() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var status = 404
        var body = ""
        var contentType = "application/json"
        server.createContext("/v1/update") { exchange ->
            val bytes = body.toByteArray()
            exchange.responseHeaders.set("Content-Type", contentType)
            if (status == 302) exchange.responseHeaders.set("Location", "/v1/other")
            exchange.sendResponseHeaders(status, if (status == 404 || status == 302) -1 else bytes.size.toLong())
            if (status != 404 && status != 302) exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        server.start()
        try {
            val api = ParentApi(server.address.port)
            assertNull(api.updateInfo())
            status = 302
            assertThrows(IOException::class.java) { api.updateInfo() }
            status = 200
            for (bad in listOf(
                """{"versionCode":0,"sha256":"${"a".repeat(64)}","size":1}""",
                """{"versionCode":1.0,"sha256":"${"a".repeat(64)}","size":1}""",
                """{"versionCode":1,"sha256":"${"A".repeat(64)}","size":1}""",
                """{"versionCode":1,"sha256":"${"a".repeat(64)}","size":33554433}"""
            )) {
                body = bad
                assertThrows(IOException::class.java) { api.updateInfo() }
            }
            contentType = "application/vnd.android.package-archive"
            body = "wrong"
            val update = TabletUpdate(1, "a".repeat(64), body.length.toLong())
            assertThrows(IOException::class.java) { api.downloadUpdate(update, directory.root) }
            assertTrue(directory.root.listFiles()!!.isEmpty())
            contentType = "text/plain"
            assertThrows(IOException::class.java) { api.downloadUpdate(update, directory.root) }
            assertTrue(directory.root.listFiles()!!.isEmpty())
        } finally { server.stop(0) }
    }

}
