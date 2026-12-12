package shotcall.game

/** A kiosk run is abandoned after 12 seconds without an accepted call, never at the normal buzzer. */
internal class BoothIdle(startedAt: Long) {
    private var lastCallAt = startedAt

    fun acceptedCall(atMs: Long) {
        lastCallAt = atMs
    }

    fun shouldLeave(now: Long, endsAt: Long): Boolean =
        now < endsAt && now - lastCallAt >= 12_000
}
