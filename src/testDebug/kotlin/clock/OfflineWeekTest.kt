package clock.probe

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OfflineWeekTest {
    @get:Rule val directory = TemporaryFolder()
    private fun morning() = JSONObject("""{
        "version":1,"instance":"one","revision":3,"planRevision":2,"nowMs":100000,
        "untilMs":604800000,"current":{"name":"Get dressed","endsMs":220000},"next":"Breakfast",
        "slots":[{"name":"Get dressed","startMs":90000,"endsMs":220000},
        {"name":"Breakfast","startMs":220000,"endsMs":520000},
        {"name":"Brush teeth","startMs":600000,"endsMs":720000}]}""")

    @Test fun storiesClearQuietlyAfterFiveMinutesEvenOffline() {
        val data = JSONObject("""{
            "version":1,"instance":"one","revision":3,"planRevision":2,"nowMs":120000,
            "untilMs":604800000,"current":{"name":"Get dressed","endsMs":180000},"next":"Stories",
            "slots":[{"name":"Get dressed","startMs":60000,"endsMs":180000},
            {"name":"Stories","startMs":180000,"endsMs":480000,"untimed":true}]}""")
        val disk = WeekDisk(File(directory.root, "stories"), 8)
        disk.save(decodeOffline(data, 0))
        val mirror = requireNotNull(disk.load(1000))
        val events = LinkedFinish()
        events.update(mirror, 59000, true, false)
        events.update(mirror, 60000, true, false)
        assertEquals("Stories", mirror.countdownAt(60000)?.name)
        assertEquals("Stories", mirror.countdownAt(359999)?.name)
        assertNull(mirror.frameAt(360000).current)
        assertFalse(events.update(mirror, 360000, true, false))
        val face = requireNotNull(mirror.countdownAt(60000))
        assertNull(face.displayRemaining)
        val dial = Dial(java.time.LocalTime.NOON, face.displayRemaining, face.slices)
        assertTrue(dial.sectors.last().untimed)
        assertEquals(30f, dial.sectors.last().degrees, .01f)
        assertFalse(dial.sectors.first().untimed)
        assertEquals(TimerText("", ""), timerText(dial, face.displayRemaining, false))
        assertNull(events.screen)
        assertEquals(0L, events.ringUntil)
    }

    @Test fun disconnectedMorningUsesExactStartAndEnd() {
        val m = decodeOffline(morning(),5000)
        assertEquals("Get dressed",m.frameAt(124999).current?.name)
        assertEquals("Breakfast",m.frameAt(125000).current?.name)
        assertEquals(300000L,m.remainingAt(125000))
        assertNull(m.frameAt(125000).next)
        assertNull(m.frameAt(425000).current)
        assertEquals(80000L,m.wakeIn(425000))
        assertEquals("Brush teeth",m.frameAt(505000).current?.name)
        assertNull(m.frameAt(625000).current)
        assertNull(m.frameAt(604800000).current)
    }

    @Test fun diskRestartNeverRestartsTheCountdown() {
        val file=File(directory.root,"week")
        val disk=WeekDisk(file,8)
        disk.save(decodeOffline(morning(),5000))
        val restored=requireNotNull(WeekDisk(file,8).load(135000))
        assertEquals(290000L,restored.remainingAt(135000))
        assertEquals("Breakfast",restored.frameAt(135000).current?.name)
        assertNull(disk.load(4000))
        assertNull(WeekDisk(file,9).load(135000))
        assertNull(disk.load(604800000))
        file.writeText("{")
        assertNull(disk.load(135000))
    }

    @Test fun rejectOverlapExpiredHorizonAndInconsistentHead(){
        val bad=morning()
        bad.getJSONArray("slots").getJSONObject(1).put("startMs",219999)
        for (data in listOf(bad,morning().put("untilMs",99999),morning().put("untilMs",999999999),
                morning().put("current",JSONObject.NULL).put("next",JSONObject.NULL),
                morning().put("planRevision",-1))) {
            assertThrows(IllegalArgumentException::class.java){decodeOffline(data,0)}
        }
    }

    @Test fun futureEditRefreshesWithoutRewindingTheCurrentTimer(){
        val first=decodeOffline(morning(),5000)
        val changed=morning().put("planRevision",3)
        changed.getJSONArray("slots").getJSONObject(2).put("name","Read")
        val newer=first.acceptWeek(decodeOffline(changed,15000))
        assertEquals("Read",newer.frameAt(505000).current?.name)
        assertEquals(110000L,newer.remainingAt(15000))
        assertSame(newer,newer.acceptWeek(first))
        val different=decodeOffline(morning().put("instance","other").put("revision",0),16000)
        assertSame(different,newer.acceptWeek(different))
    }

    @Test fun javaMatchesSharedSlotFixtures() {
        val rows=File("build/fixtures/slots.txt").readLines().drop(1)
        assertEquals(14,rows.size)
        for (row in rows){
            val fields=row.split(" ")
            val v=fields.take(5).map{it.toBigInteger()}
            assertEquals(row,fields[5].toBoolean(),RoutineClock.__default.InSlot(v[0],v[2],v[3]))
            assertEquals(row,fields[6].toBoolean(),RoutineClock.__default.ValidSlot(v[1],v[2],v[3],v[4]))
        }
    }

    @Test fun rebootResumesAtCurrentStepAndAnchorsTheNewBoot() {
        val file = File(directory.root, "week")
        WeekDisk(file, 8).save(decodeOffline(morning(), 5000))
        val rebooted = WeekDisk(file, 9)
        val breakfast = requireNotNull(rebooted.load(12000, 230000))
        assertEquals("Breakfast", breakfast.frameAt(12000).current?.name)
        assertEquals(290000L, breakfast.remainingAt(12000))
        // A second app start on this boot must ignore a backwards wall-clock adjustment.
        val restarted = requireNotNull(WeekDisk(file, 9).load(22000, 95000))
        assertEquals(280000L, restarted.remainingAt(22000))
        assertNull(WeekDisk(file, 10).load(12000, 220000))
    }

    @Test fun rebootInGapLeavesDisplayIdleUntilNextStep() {
        val file = File(directory.root, "week")
        WeekDisk(file, 8).save(decodeOffline(morning(), 5000))
        val recovered = requireNotNull(WeekDisk(file, 10).load(1000, 520000))
        assertNull(recovered.frameAt(1000).current)
        assertEquals(80000L, recovered.wakeIn(1000))
        assertEquals("Brush teeth", recovered.frameAt(81000).current?.name)
    }

    @Test fun rebootRejectsUntrustedOrImpossibleTimes() {
        val file = File(directory.root, "week")
        WeekDisk(file, 8).save(decodeOffline(morning(), 5000))
        val disk = WeekDisk(file, 9)
        assertNull(disk.load(5000, -1))
        assertNull(disk.load(5000, 104999))
        assertNull(disk.load(5000, 604800000))
        assertNull(WeekDisk(file, 7).load(5000, 250000))
        assertNull(WeekDisk(file, -1).load(5000, 250000))
    }

    @Test fun generatedJavaMatchesCacheTimeExamples() {
        val rows = File("build/fixtures/cache_time.txt").readLines().drop(1)
        assertEquals(20, rows.size)
        for (row in rows) {
            val v = row.split(" ").map(String::toLong)
            assertEquals(row, v[7], cacheTime(v[0].toInt(), v[1].toInt(), v[2], v[3], v[4], v[5], v[6]))
        }
    }
}
