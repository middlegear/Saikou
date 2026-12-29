package ani.saikou.media.anime.mpv

/** One instance per HTTP playback request. Times are monotonic milliseconds. */
internal class StreamRecovery(startMs: Long, now: Long) {
    var resumeMs = startMs
        private set
    private var lastProgress = now
    private var retries = 0
    private var disconnected = false
    private var previousCache = 0L
    private var reconnecting = false

    fun suspendChecks(now: Long) {
        lastProgress = now
    }

    fun check(
        now: Long, position: Long, cache: Long, opening: Boolean,
        interrupted: Boolean, online: () -> Boolean
    ): Action {
        if (!opening && position != resumeMs) {
            // An early end can arrive between checks. Capture its final timestamp
            // without counting the interruption as successful playback.
            resumeMs = position
            reconnecting = false
            if (!interrupted) {
                lastProgress = now
                retries = 0
                disconnected = false
            }
        }
        if (cache > previousCache && !interrupted) {
            lastProgress = now
            reconnecting = false
        }
        previousCache = cache
        val elapsed = now - lastProgress
        if (elapsed < 2_000L) return Action.WAIT
        if (!online()) {
            disconnected = true
            return if (elapsed >= 12_000L) Action.OFFLINE else Action.WAIT
        }
        // A live connection may refill the cache itself when connectivity returns.
        // An early EOF has already closed the stream, so it cannot refill.
        if (disconnected && !interrupted && !opening) {
            disconnected = false
            retries = 0
            reconnecting = true
            lastProgress = now
            return Action.WAIT
        }
        // Give MPV time to reconnect on slow links before replacing the stream.
        if (!interrupted && !disconnected && !reconnecting && elapsed < (if (opening) 30_000L else 12_000L)) {
            return Action.WAIT
        }
        if (retries >= 3 && !disconnected) return Action.MANUAL
        if (disconnected) retries = 0
        disconnected = false
        reconnecting = false
        retries++
        lastProgress = now
        previousCache = 0L
        return Action.RELOAD
    }

    enum class Action { WAIT, OFFLINE, RELOAD, MANUAL }

    companion object {
        fun prematureEnd(position: Long, duration: Long): Boolean =
            duration > 0L && duration - position > 3_000L
    }
}
