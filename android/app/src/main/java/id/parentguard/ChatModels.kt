package id.parentguard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ChatMessage(
    val id: Long,
    val sender: String,
    val type: String,
    val body: String,
    val packageName: String? = null,
    val appName: String? = null,
    val minutes: Int? = null,
    val status: String? = null,
    val clientUuid: String,
    val deliveredAt: String? = null,
    val readAt: String? = null,
    val createdAt: String? = null,
    val isPendingOffline: Boolean = false,
)

data class QueuedChatMessage(
    val clientUuid: String,
    val type: String,
    val body: String,
    val packageName: String? = null,
    val createdAtMs: Long,
)

data class ChatFetchResult(
    val messages: List<ChatMessage>,
    val unreadCount: Int,
)

sealed class ChatSendResult {
    data class Success(val message: ChatMessage) : ChatSendResult()
    data class RateLimited(val retryAfterSeconds: Long, val message: String) : ChatSendResult()
    data class ValidationError(val message: String) : ChatSendResult()
    data object NetworkError : ChatSendResult()
}

interface KeyValueStore {
    fun getString(key: String, def: String? = null): String?
    fun putString(key: String, value: String)
}

class PrefsKeyValueStore(ctx: Context, name: String) : KeyValueStore {
    private val prefs = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun getString(key: String, def: String?): String? = prefs.getString(key, def)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}

/**
 * Pengelola cooldown & kuota kirim anak di sisi klien (10 dtk, 30/jam, 200/hari).
 */
class ChatCooldownManager(
    private val store: KeyValueStore,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val keyTimestamps = "chat_sent_timestamps_json"
    private val keyBlockedUntil = "chat_blocked_until_ms"

    fun recordSent() {
        val now = nowMs()
        val list = pruneOld(loadTimestamps(), now)
        list.add(now)
        saveTimestamps(list)
        val blockedUntil = maxOf(loadBlockedUntil(), now + BURST_COOLDOWN_MS)
        store.putString(keyBlockedUntil, blockedUntil.toString())
    }

    fun applyServerRetryAfter(seconds: Long) {
        val now = nowMs()
        val target = now + (seconds.coerceAtLeast(1L) * 1000L)
        if (target > loadBlockedUntil()) {
            store.putString(keyBlockedUntil, target.toString())
        }
    }

    fun remainingCooldownSeconds(): Long {
        val now = nowMs()
        val blockedUntil = loadBlockedUntil()
        var waitMs = (blockedUntil - now).coerceAtLeast(0L)

        val list = pruneOld(loadTimestamps(), now)
        val oneHourAgo = now - HOUR_MS
        val inLastHour = list.filter { it >= oneHourAgo }
        if (inLastHour.size >= MAX_PER_HOUR) {
            val oldestHour = inLastHour.minOrNull() ?: now
            waitMs = maxOf(waitMs, (oldestHour + HOUR_MS) - now)
        }

        if (list.size >= MAX_PER_DAY) {
            val oldestDay = list.minOrNull() ?: now
            waitMs = maxOf(waitMs, (oldestDay + DAY_MS) - now)
        }

        return if (waitMs <= 0L) 0L else ((waitMs + 999L) / 1000L)
    }

    fun canSendNow(): Boolean = remainingCooldownSeconds() <= 0L

    private fun loadBlockedUntil(): Long =
        store.getString(keyBlockedUntil)?.toLongOrNull() ?: 0L

    private fun loadTimestamps(): MutableList<Long> {
        val raw = store.getString(keyTimestamps) ?: return mutableListOf()
        if (raw.isBlank()) return mutableListOf()
        return raw.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .toMutableList()
    }

    private fun saveTimestamps(list: List<Long>) {
        store.putString(keyTimestamps, list.joinToString(","))
    }

    private fun pruneOld(list: List<Long>, now: Long): MutableList<Long> {
        val cutoff = now - DAY_MS
        return list.filter { it >= cutoff }.toMutableList()
    }

    companion object {
        const val BURST_COOLDOWN_MS = 10_000L
        const val HOUR_MS = 3_600_000L
        const val DAY_MS = 86_400_000L
        const val MAX_PER_HOUR = 30
        const val MAX_PER_DAY = 200
    }
}

/**
 * Antrean offline idempoten berbasis client_uuid agar pengiriman ulang aman saat jaringan kembali.
 */
class ChatOfflineQueue(
    private val store: KeyValueStore,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val keyQueue = "chat_offline_queue_json"

    fun enqueue(
        type: String,
        body: String,
        packageName: String? = null,
        clientUuid: String = UUID.randomUUID().toString(),
    ): QueuedChatMessage {
        val list = peekAll().toMutableList()
        val existing = list.firstOrNull { it.clientUuid == clientUuid }
        if (existing != null) return existing

        val item = QueuedChatMessage(
            clientUuid = clientUuid,
            type = type,
            body = body,
            packageName = packageName,
            createdAtMs = nowMs(),
        )
        list.add(item)
        save(list)
        return item
    }

    fun peekAll(): List<QueuedChatMessage> {
        val raw = store.getString(keyQueue) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 5) return@mapNotNull null
                val uuid = decodeField(parts[0])
                if (uuid.isBlank()) return@mapNotNull null
                QueuedChatMessage(
                    clientUuid = uuid,
                    type = decodeField(parts[1]).ifBlank { "text" },
                    body = decodeField(parts[2]),
                    packageName = decodeField(parts[3]).ifBlank { null },
                    createdAtMs = parts[4].toLongOrNull() ?: 0L,
                )
            }
            .toList()
    }

    fun removeByUuid(clientUuid: String) {
        val remaining = peekAll().filterNot { it.clientUuid == clientUuid }
        save(remaining)
    }

    fun clear() {
        store.putString(keyQueue, "")
    }

    private fun save(list: List<QueuedChatMessage>) {
        val encoded = list.joinToString("\n") { item ->
            listOf(
                encodeField(item.clientUuid),
                encodeField(item.type),
                encodeField(item.body),
                encodeField(item.packageName ?: ""),
                item.createdAtMs.toString(),
            ).joinToString("\t")
        }
        store.putString(keyQueue, encoded)
    }

    private fun encodeField(v: String): String =
        java.net.URLEncoder.encode(v, "UTF-8")

    private fun decodeField(v: String): String =
        try { java.net.URLDecoder.decode(v, "UTF-8") } catch (_: Exception) { v }
}

object ChatCacheStore {
    private const val PREF_NAME = "pg_chat_cache"
    private const val KEY_MESSAGES = "messages_json"

    fun load(ctx: Context): List<ChatMessage> {
        val raw = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MESSAGES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ChatMessage>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(parseMessageJson(o))
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(ctx: Context, messages: List<ChatMessage>) {
        val arr = JSONArray()
        messages.takeLast(100).forEach { m ->
            val meta = JSONObject()
                .put("package", m.packageName ?: "")
                .put("app_name", m.appName ?: "")
                .put("minutes", m.minutes ?: 0)
                .put("status", m.status ?: "")
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("sender", m.sender)
                    .put("type", m.type)
                    .put("body", m.body)
                    .put("meta", meta)
                    .put("client_uuid", m.clientUuid)
                    .put("delivered_at", m.deliveredAt ?: "")
                    .put("read_at", m.readAt ?: "")
                    .put("created_at", m.createdAt ?: "")
            )
        }
        ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MESSAGES, arr.toString())
            .apply()
    }

    fun parseMessageJson(o: JSONObject): ChatMessage {
        val meta = o.optJSONObject("meta")
        return ChatMessage(
            id = o.optLong("id", 0L),
            sender = o.optString("sender", "child"),
            type = o.optString("type", "text"),
            body = o.optString("body", ""),
            packageName = meta?.optString("package")?.ifBlank { null },
            appName = meta?.optString("app_name")?.ifBlank { null },
            minutes = if (meta != null && meta.has("minutes") && !meta.isNull("minutes")) meta.optInt("minutes") else null,
            status = meta?.optString("status")?.ifBlank { null },
            clientUuid = o.optString("client_uuid", ""),
            deliveredAt = o.optString("delivered_at").ifBlank { null },
            readAt = o.optString("read_at").ifBlank { null },
            createdAt = o.optString("created_at").ifBlank { null },
        )
    }
}
