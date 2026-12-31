package clock.probe

internal fun canLink(session: Session, unlocked: Boolean, failed: Boolean) =
    unlocked && !failed && session.current == null && session.queue.isEmpty()

internal fun canUnlink(pending: Boolean, busy: Boolean, storageFailed: Boolean) =
    !pending && !busy && !storageFailed
