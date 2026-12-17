package io.github.nolanbetter.phoenix.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    /** "user" or "assistant". */
    val role: String,
    val text: String,
    val at: Long = System.currentTimeMillis(),
    val model: String? = null,
    val stopped: Boolean = false,
    val error: String? = null,
    val seconds: Double? = null,
    /** Whether this was said out loud in a voice chat. */
    val spoken: Boolean = false,
    /** Tasks Phoenix added while writing this answer. */
    val tasks: List<String> = emptyList(),
) {
    val isUser: Boolean get() = role == "user"
}

@Serializable
data class Chat(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New chat",
    val created: Long = System.currentTimeMillis(),
    val updated: Long = created,
    val messages: List<ChatMessage> = emptyList(),
    val unread: Boolean = false,
    /** Whether the title was set by the user (so it isn't replaced). */
    val named: Boolean = false,
)

class TooManyChatsException : Exception(
    "You already have ${ChatStore.MAX_CHATS} chats, the most Phoenix keeps. Delete one to start a new chat."
)

/**
 * Chats, one JSON file each in [dir]. Like the Windows app, Phoenix keeps
 * up to [MAX_CHATS]. Everything is in memory too; there are at most ten.
 */
class ChatStore(private val dir: File) {
    companion object {
        const val MAX_CHATS = 10
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** A title from the first message: its first line, cut at a word near 40 characters. */
        fun titleFrom(text: String): String {
            val line = text.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                .replace(Regex("\\s+"), " ")
            if (line.isEmpty()) return "New chat"
            if (line.length <= 40) return line
            val cut = line.take(40)
            val space = cut.lastIndexOf(' ')
            return (if (space > 20) cut.take(space) else cut).trimEnd(',', '.', ';', ':') + "…"
        }
    }

    private val lock = Any()
    private val _chats = MutableStateFlow<List<Chat>>(emptyList())
    /** Newest first. */
    val chats: StateFlow<List<Chat>> = _chats.asStateFlow()

    init {
        dir.mkdirs()
        val loaded = dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            runCatching { json.decodeFromString(Chat.serializer(), f.readText()) }.getOrNull()
        }
        _chats.value = loaded.sortedByDescending { it.updated }
    }

    fun get(id: String?): Chat? = id?.let { i -> _chats.value.firstOrNull { it.id == i } }

    fun create(): Chat = synchronized(lock) {
        if (_chats.value.size >= MAX_CHATS) throw TooManyChatsException()
        val chat = Chat()
        save(chat)
        _chats.value = listOf(chat) + _chats.value
        chat
    }

    /** Changes a chat and saves it. Returns the new chat, or null if it's gone. */
    fun update(id: String, touch: Boolean = true, change: (Chat) -> Chat): Chat? = synchronized(lock) {
        val old = get(id) ?: return null
        var chat = change(old)
        if (touch) chat = chat.copy(updated = System.currentTimeMillis())
        save(chat)
        _chats.value = (_chats.value.filter { it.id != id } + chat).sortedByDescending { it.updated }
        chat
    }

    fun rename(id: String, title: String) {
        val t = title.trim().take(80)
        if (t.isEmpty()) return
        update(id, touch = false) { it.copy(title = t, named = true) }
    }

    fun markRead(id: String) {
        if (get(id)?.unread == true) update(id, touch = false) { it.copy(unread = false) }
    }

    fun delete(id: String) = synchronized(lock) {
        File(dir, "$id.json").delete()
        _chats.value = _chats.value.filter { it.id != id }
    }

    private fun save(chat: Chat) {
        val file = File(dir, "${chat.id}.json")
        val tmp = File(dir, "${chat.id}.json.tmp")
        tmp.writeText(json.encodeToString(Chat.serializer(), chat))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
