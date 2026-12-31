package clock.probe

import RoutineClock.__default as Rules
import java.io.InputStream

internal fun offlineAction(now: Long, deadline: Long, expected: Long, current: Long,
                           running: Boolean, confirmed: Boolean, online: Boolean): Int =
    Rules.OfflineAction(now.toBigInteger(), deadline.toBigInteger(), expected.toBigInteger(),
        current.toBigInteger(), running, confirmed, online).intValueExact()

internal fun checkOffline(input: InputStream): Int = input.bufferedReader().useLines { lines ->
    lines.drop(1).onEach { row ->
        val columns = row.split(' ')
        fun number(i: Int) = columns[i].toLong()
        fun flag(i: Int) = columns[i].toBooleanStrict()
        check(offlineAction(number(0), number(1), number(2), number(3),
            flag(4), flag(5), flag(6)) == columns[7].toInt()) { "Offline case failed: $row" }
    }.count()
}
