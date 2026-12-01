package id.parentguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLogicTest {

    private class InMemoryStore : KeyValueStore {
        private val map = mutableMapOf<String, String>()
        override fun getString(key: String, def: String?): String? = map[key] ?: def
        override fun putString(key: String, value: String) {
            map[key] = value
        }
    }

    @Test
    fun cooldownManager_enforces10SecondBurstCooldown() {
        var now = 1_000_000L
        val mgr = ChatCooldownManager(InMemoryStore()) { now }

        assertTrue(mgr.canSendNow())
        assertEquals(0L, mgr.remainingCooldownSeconds())

        mgr.recordSent()
        assertFalse(mgr.canSendNow())
        assertEquals(10L, mgr.remainingCooldownSeconds())

        now += 4_000L
        assertEquals(6L, mgr.remainingCooldownSeconds())

        now += 6_000L
        assertTrue(mgr.canSendNow())
        assertEquals(0L, mgr.remainingCooldownSeconds())
    }

    @Test
    fun cooldownManager_enforcesHourlyLimitAndServerRetryAfter() {
        var now = 10_000_000L
        val mgr = ChatCooldownManager(InMemoryStore()) { now }

        repeat(30) {
            mgr.recordSent()
            now += 15_000L
        }

        // 30 messages sent within ~7.5 minutes -> hourly cap active
        assertFalse(mgr.canSendNow())
        assertTrue(mgr.remainingCooldownSeconds() > 2_000L)

        // Server 429 Retry-After extends block
        val mgr2 = ChatCooldownManager(InMemoryStore()) { now }
        mgr2.applyServerRetryAfter(45L)
        assertFalse(mgr2.canSendNow())
        assertEquals(45L, mgr2.remainingCooldownSeconds())
    }

    @Test
    fun offlineQueue_enqueuesIdempotentlyAndRemovesByUuid() {
        var now = 5_000L
        val store = InMemoryStore()
        val queue = ChatOfflineQueue(store) { now }

        val first = queue.enqueue("text", "Aku sudah sampai", clientUuid = "uuid-1")
        val dup = queue.enqueue("text", "Aku sudah sampai", clientUuid = "uuid-1")
        assertEquals(first.clientUuid, dup.clientUuid)
        assertEquals(1, queue.peekAll().size)

        queue.enqueue("time_request", "", packageName = "com.game.test", clientUuid = "uuid-2")
        assertEquals(2, queue.peekAll().size)

        queue.removeByUuid("uuid-1")
        val remaining = queue.peekAll()
        assertEquals(1, remaining.size)
        assertEquals("uuid-2", remaining[0].clientUuid)
        assertEquals("com.game.test", remaining[0].packageName)
    }
}
