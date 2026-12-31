package clock.probe

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import javax.crypto.KeyGenerator

class TabletLinkTest {
    @get:Rule val directory = TemporaryFolder()
    private val file get() = File(directory.root, "link")
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val origin = "https://nas.example:9443"
    private val read = "a".repeat(32)
    private val command = "b".repeat(32)
    private val line = "$origin $read $command"
    private fun store() = LinkStore(file) { key }

    @Test fun eachPairingGetsANewCache() {
        val link = TabletLink.parse(line)
        assertEquals(origin, link.origin)
        assertEquals(read, link.readToken)
        assertEquals(command, link.commandToken)
        assertNotEquals(link.cacheId, TabletLink.parse(line).cacheId)
        assertEquals(link.cacheId, UUID.fromString(link.cacheId).toString())
        assertFalse(link.toString().contains(read))
        assertFalse(link.toString().contains(command))
    }

    @Test fun onlyAcceptsOneValidPairingLine() {
        listOf("", origin, line.replace("https", "http"), "$origin $read $read",
            "$origin $read bad", "$line extra", "$line\n", "$origin\n$read $command").forEach {
            assertThrows(IllegalArgumentException::class.java) { TabletLink.parse(it) }
        }
    }

    @Test fun encryptedPairingSurvivesRestartUntilCleared() {
        val link = TabletLink.parse(line)
        assertNull(store().load())
        store().save(link)
        val saved = requireNotNull(store().load())
        assertEquals(link.cacheId, saved.cacheId)
        assertEquals(origin, saved.origin)
        assertEquals(read, saved.readToken)
        assertEquals(command, saved.commandToken)
        val first = file.readBytes()
        assertFalse(first.decodeToString().contains(read))
        assertFalse(first.decodeToString().contains(command))
        store().save(link)
        assertFalse(first.contentEquals(file.readBytes()))
        store().clear()
        assertNull(store().load())
        assertTrue(directory.root.listFiles()!!.isEmpty())
    }

    @Test fun corruptOrTruncatedFileIsNeverTreatedAsUnpaired() {
        store().save(TabletLink.parse(line))
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = bytes.last().inc()
        file.writeBytes(bytes)
        assertThrows(GeneralSecurityException::class.java) { store().load() }
        file.writeBytes(byteArrayOf())
        assertThrows(IOException::class.java) { store().load() }
    }

    @Test fun failedKeyAccessPreservesExistingPairing() {
        val link = TabletLink.parse(line)
        store().save(link)
        val locked = LinkStore(file) { throw GeneralSecurityException() }
        assertThrows(GeneralSecurityException::class.java) { locked.save(TabletLink.parse(line)) }
        assertEquals(link.cacheId, store().load()?.cacheId)
    }
}
