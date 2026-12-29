package top.yukonga.authix.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockSessionTest {
    private var now = 30L
    private val session = LockSession { now }

    @Test fun checksDeadlineBeforeRenderingEvenWithoutTimer() {
        session.leave(30_000)
        now += 29_999
        assertFalse(session.resume())
        session.leave(60_000)
        now += 20_000
        session.leave(60_000)
        now += 40_000
        assertTrue(session.resume())
        session.leave(0)
        assertTrue(session.expired())
    }

    @Test fun authorizationCannotBeReusedOrTransferred() {
        val old = session.challenge("qr:one")
        val active = session.challenge("backup")
        assertFalse(session.consume(old, "qr:one"))
        assertFalse(session.consume(active, "qr:one"))
        assertTrue(session.consume(active, "backup"))
        assertFalse(session.consume(active, "backup"))
        val left = session.challenge("backup")
        session.leave(30_000)
        session.resume()
        assertFalse(session.consume(left, "backup"))
        val locked = session.challenge("qr:two")
        session.invalidate()
        assertFalse(session.consume(locked, "qr:two"))
    }
}
