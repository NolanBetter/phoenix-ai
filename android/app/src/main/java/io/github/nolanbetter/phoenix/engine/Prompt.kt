package io.github.nolanbetter.phoenix.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One earlier message in a conversation. */
data class Turn(val user: Boolean, val text: String)

object Prompt {
    /** Matches the Windows app's voice hint. */
    const val VOICE_HINT = "The user is talking with you out loud, and your answer will be read aloud. " +
        "Answer in a few short, natural spoken sentences. Don't use markdown, lists, tables, headings, emoji or code unless they ask for it."

    fun system(voice: Boolean, now: Date = Date(), tasks: Boolean = true): String {
        val date = SimpleDateFormat("EEEE, MMMM d, yyyy, h:mm a", Locale.US).format(now)
        val zone = java.util.TimeZone.getDefault().id
        var base = "You are Phoenix, a helpful AI assistant. You run entirely on the user's phone, " +
            "so their messages stay private and you work without internet. You can't browse the web " +
            "or see anything outside this chat. Be friendly, clear and to the point. " +
            "It's now $date ($zone)."
        if (tasks) {
            base += " You keep the user's task list: when they ask you to remind them of something, remember a to-do, " +
                "or add a task, call add_task (with a due date if they gave a time), then confirm it in one short sentence. " +
                "Use list_tasks when they ask what they have to do, and complete_task when they say they finished something. " +
                "Don't call these tools for anything else."
        }
        return if (voice) "$base\n\n$VOICE_HINT" else base
    }

    /** A rough token count: about 3.5 characters per token for English. */
    fun estimateTokens(text: String): Int = (text.length / 3.5).toInt() + 4

    /**
     * The most recent turns that fit in [budget] tokens, oldest first. It
     * keeps whole user/assistant pairs and always starts with a user turn.
     */
    fun fit(history: List<Turn>, budget: Int): List<Turn> {
        var used = 0
        var start = history.size
        for (i in history.indices.reversed()) {
            val cost = estimateTokens(history[i].text)
            if (used + cost > budget) break
            used += cost
            start = i
        }
        var kept = history.subList(start, history.size)
        while (kept.isNotEmpty() && !kept.first().user) kept = kept.drop(1)
        return kept
    }
}

/**
 * Splits streamed text into pieces to speak: the first piece as soon as a
 * sentence of about [first] characters is there (so the voice starts
 * quickly), then larger pieces (so it sounds natural). Same idea as the
 * Windows app.
 */
class SentenceChunker(private val first: Int = 30, private val later: Int = 140) {
    private val buf = StringBuilder()
    private var spoken = 0

    fun feed(delta: String): List<String> {
        buf.append(delta)
        val out = mutableListOf<String>()
        while (true) {
            val min = if (spoken == 0 && out.isEmpty()) first else later
            val end = sentenceEnd(buf, min) ?: break
            val piece = buf.substring(0, end).trim()
            buf.delete(0, end)
            if (piece.isNotEmpty()) out += piece
        }
        spoken += out.size
        return out
    }

    /** Whatever's left at the end. */
    fun flush(): String? = buf.toString().trim().also { buf.clear() }.ifEmpty { null }

    /** Where the first sentence that ends at or after [min] characters ends, or null. */
    private fun sentenceEnd(s: CharSequence, min: Int): Int? {
        for (i in 0 until s.length - 1) {
            val c = s[i]
            val next = s[i + 1]
            val boundary = (c in ".!?:;" && (next == ' ' || next == '\n')) || (c == '\n' && next == '\n')
            if (boundary && i + 1 >= min) return i + 1
        }
        return null
    }
}

/**
 * Turns an answer into text for the voice: code blocks become a short
 * note, links keep their words, and markdown symbols go.
 */
fun speakableText(markdown: String): String {
    var t = markdown
    t = Regex("```[\\s\\S]*?(```|$)").replace(t, " (The code is on screen.) ")
    t = Regex("`([^`]*)`").replace(t, "$1")
    t = Regex("!\\[[^]]*]\\([^)]*\\)").replace(t, "")
    t = Regex("\\[([^]]+)]\\([^)]*\\)").replace(t, "$1")
    t = Regex("https?://\\S+").replace(t, "")
    t = Regex("(?m)^\\s{0,3}#{1,6}\\s*").replace(t, "")
    t = Regex("(?m)^\\s*[-*+]\\s+").replace(t, "")
    t = Regex("(?m)^\\s*>\\s?").replace(t, "")
    t = Regex("(?m)^\\s*\\|?\\s*:?-{3,}.*$").replace(t, "")
    t = t.replace("|", ", ")
    t = Regex("\\*\\*|__|~~|\\*|(?<=\\s)_|_(?=\\s)").replace(t, "")
    t = Regex("[ \\t]+").replace(t, " ")
    t = Regex("\\n{2,}").replace(t, "\n")
    return t.trim().trimStart('-', ' ')
}
