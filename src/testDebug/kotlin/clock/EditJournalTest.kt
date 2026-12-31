package clock.probe

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditJournalTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun processRestartPreservesOnlyUnacknowledgedRequest() {
        val file = File(temp.root, "pending")
        val edit = Edit("instance", "test", 7, "start", "早餐", 300000, true)
        val first = Outbox(EditJournal(file))
        first.stage(edit)
        val request = first.prepare()
        val second = Outbox(EditJournal(file))
        assertEquals(edit.copy(attempted = true), second.edit)
        second.received(request, Receipt("replay", 8))
        assertNull(EditJournal(file).load())
    }

    @Test fun damagedJournalDoesNotGenerateAnEdit() {
        val file = temp.newFile()
        file.writeText("partial")
        assertThrows(java.io.IOException::class.java) { EditJournal(file).load() }
    }
}
