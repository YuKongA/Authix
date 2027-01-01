package top.yukonga.authix.security

/** Elapsed time must include deep sleep and must not depend on the TOTP wall clock. */
class LockSession(private val elapsed: () -> Long) {
    private var deadline: Long? = null
    private var generation = 0L
    private var operation = 0L

    fun leave(timeoutMillis: Long) {
        if (deadline == null) deadline = elapsed() + timeoutMillis
        operation++
    }

    fun expired() = deadline?.let { elapsed() >= it } == true

    fun resume(): Boolean {
        val shouldLock = expired()
        deadline = null
        return shouldLock
    }

    fun invalidate() {
        generation++
        operation++
        deadline = null
    }

    // New challenges supersede old ones, even when the requested account is unchanged.
    fun challenge(purpose: String) = Challenge(generation, ++operation, purpose)

    fun consume(challenge: Challenge, purpose: String): Boolean {
        if (challenge.generation != generation || challenge.id != operation ||
            challenge.purpose != purpose || deadline != null
        ) {
            return false
        }
        operation++
        return true
    }

    class Challenge internal constructor(internal val generation: Long, internal val id: Long, internal val purpose: String)
}
