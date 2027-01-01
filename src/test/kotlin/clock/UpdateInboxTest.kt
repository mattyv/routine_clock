package clock.probe

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateInboxTest {
    @get:Rule val folder = TemporaryFolder()
    private val installed = AppIdentity("clock.probe", 3, "trusted")
    private val sample = "fixture".toByteArray()
    private val hash = MessageDigest.getInstance("SHA-256").digest(sample).joinToString("") { "%02x".format(it) }
    private val update = TabletUpdate(4, hash, sample.size.toLong())
    private var downloads = 0
    private fun inbox(candidate: AppIdentity = installed.copy(version = 4)) =
        UpdateInbox(folder.root, installed, { candidate }) { _, dir ->
            downloads++
            File.createTempFile("temp", ".apk", dir).apply { writeBytes(sample) }
        }

    @Test fun cacheOnlyNewAndVerifiedUpdates() {
        val cache = inbox()
        assertNull(cache.prepare(null))
        assertNull(cache.prepare(update.copy(versionCode = 3)))
        assertEquals(0, downloads)
        val apk = requireNotNull(cache.prepare(update))
        assertArrayEquals(sample, apk.readBytes())
        assertEquals(apk, inbox().prepare(update))
        assertEquals(1, downloads)
        apk.writeText("invalid")
        assertArrayEquals(sample, requireNotNull(cache.prepare(update)).readBytes())
        assertEquals(2, downloads)
        cache.prepare(null)
        assertFalse(apk.exists())
    }

    @Test fun discardTamperedOrWrongSignerFiles() {
        assertThrows(IOException::class.java) { inbox(installed.copy(signer = "other", version = 4)).prepare(update) }
        assertThrows(IOException::class.java) { inbox().prepare(update.copy(sha256 = "0".repeat(64))) }
        assertTrue(folder.root.walk().none { it.isFile })
    }
}
