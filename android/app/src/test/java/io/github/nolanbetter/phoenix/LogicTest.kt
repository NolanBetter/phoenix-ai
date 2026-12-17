package io.github.nolanbetter.phoenix

import io.github.nolanbetter.phoenix.data.ChatStore
import io.github.nolanbetter.phoenix.data.Device
import io.github.nolanbetter.phoenix.data.TooManyChatsException
import io.github.nolanbetter.phoenix.data.formatBytes
import io.github.nolanbetter.phoenix.engine.Prompt
import io.github.nolanbetter.phoenix.engine.SentenceChunker
import io.github.nolanbetter.phoenix.engine.Turn
import io.github.nolanbetter.phoenix.engine.speakableText
import io.github.nolanbetter.phoenix.ui.MdBlock
import io.github.nolanbetter.phoenix.ui.Markdown
import io.github.nolanbetter.phoenix.ui.needsConfirm
import io.github.nolanbetter.phoenix.update.GhAsset
import io.github.nolanbetter.phoenix.update.GhRelease
import io.github.nolanbetter.phoenix.update.Releases
import io.github.nolanbetter.phoenix.update.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.file.Files

class LogicTest {
    @Test
    fun versions() {
        assertTrue(Versions.newer("0.5.1", "0.5.0"))
        assertTrue(Versions.newer("0.10.0", "0.9.9"))
        assertTrue(Versions.newer("v1.0.0", "0.99.0"))
        assertFalse(Versions.newer("0.5.0", "0.5.0"))
        assertFalse(Versions.newer("0.4.1", "0.5.0"))
        assertEquals(0, Versions.compare("0.5.0-debug", "0.5.0"))
    }

    @Test
    fun picksTheApkFromARelease() {
        val apk = GhAsset("PhoenixAI-0.5.0.apk", "https://x/PhoenixAI-0.5.0.apk", 1000, "sha256:" + "a".repeat(64))
        val rel = GhRelease(
            tag = "v0.5.0",
            body = "notes",
            assets = listOf(
                GhAsset("PhoenixAI-Setup-0.5.0.exe", "https://x/setup.exe", 10),
                GhAsset("PhoenixAI-Setup-0.5.0.exe.sha256", "https://x/setup.sha", 1),
                apk,
                GhAsset("PhoenixAI-0.5.0.apk.sha256", "https://x/apk.sha", 1),
            ),
        )
        val app = Releases.androidApp(rel)!!
        assertEquals("0.5.0", app.version)
        assertEquals(apk, app.apk)
        assertEquals("PhoenixAI-0.5.0.apk.sha256", app.checksum?.name)
        assertEquals("a".repeat(64), Releases.expectedSha256(app.apk, null))
        // Without GitHub's digest, the .sha256 file is used.
        val noDigest = apk.copy(digest = null)
        assertEquals("b".repeat(64), Releases.expectedSha256(noDigest, "${"B".repeat(64)}  PhoenixAI-0.5.0.apk\n"))
        assertNull(Releases.expectedSha256(noDigest, "not a hash"))
        // Releases without an APK (the Windows-only ones) and drafts are skipped.
        assertNull(Releases.androidApp(rel.copy(assets = rel.assets.take(2))))
        assertNull(Releases.androidApp(rel.copy(draft = true)))
    }

    @Test
    fun historyFitsTheBudget() {
        val history = (1..20).flatMap { listOf(Turn(true, "question $it " + "x".repeat(70)), Turn(false, "answer $it " + "y".repeat(70))) }
        val kept = Prompt.fit(history, 200)
        assertTrue(kept.isNotEmpty())
        assertTrue(kept.first().user)
        assertEquals(history.last(), kept.last())
        assertTrue(kept.sumOf { Prompt.estimateTokens(it.text) } <= 200)
        assertEquals(history, Prompt.fit(history, 1_000_000))
        assertTrue(Prompt.fit(history, 5).isEmpty())
        assertTrue(Prompt.system(voice = true).contains("read aloud"))
        assertFalse(Prompt.system(voice = false).contains("read aloud"))
    }

    @Test
    fun sentencesComeOutForTheVoice() {
        val ch = SentenceChunker(first = 10, later = 40)
        val out = mutableListOf<String>()
        "Sure thing. Pi is about 3.14159, which is close to 22/7. It never ends! Neat?".chunked(5).forEach { out += ch.feed(it) }
        ch.flush()?.let { out += it }
        assertEquals("Sure thing.", out[0])
        assertTrue(out.joinToString(" ").contains("3.14159"))
        assertEquals("Sure thing. Pi is about 3.14159, which is close to 22/7. It never ends! Neat?", out.joinToString(" "))
    }

    @Test
    fun speakableTextDropsMarkdownAndCode() {
        val t = speakableText("## Hello\n\nHere is **bold** and `code`:\n```go\nfmt.Println(1)\n```\nSee [the docs](https://x.y) or https://a.b/c.\n- one\n- two")
        assertFalse(t.contains("#"))
        assertFalse(t.contains("*"))
        assertFalse(t.contains("Println"))
        assertFalse(t.contains("https"))
        assertTrue(t.contains("The code is on screen"))
        assertTrue(t.contains("the docs"))
        assertTrue(t.contains("one"))
    }

    @Test
    fun markdownBlocks() {
        val blocks = Markdown.parse(
            """
            # Title
            Some *text* here
            and more.

            - one
            - two
              continued
            1. first
            2. second

            ```kotlin
            val x = 1
            ```

            | a | b |
            |---|---|
            | 1 | 2 |

            > quoted
            ---
            ```
            unfinished code while streaming
            """.trimIndent()
        )
        assertEquals(MdBlock.Heading(1, "Title"), blocks[0])
        assertEquals(MdBlock.Paragraph("Some *text* here\nand more."), blocks[1])
        val bullets = blocks[2] as MdBlock.Items
        assertFalse(bullets.ordered)
        assertEquals("two\ncontinued", bullets.items[1].text)
        assertTrue((blocks[3] as MdBlock.Items).ordered)
        assertEquals(MdBlock.Code("kotlin", "val x = 1"), blocks[4])
        assertEquals(MdBlock.Table(listOf("a", "b"), listOf(listOf("1", "2"))), blocks[5])
        assertEquals(MdBlock.Quote("quoted"), blocks[6])
        assertEquals(MdBlock.Rule, blocks[7])
        assertEquals(MdBlock.Code("", "unfinished code while streaming"), blocks[8])
    }

    @Test
    fun chatStoreKeepsTenChats() {
        val dir = Files.createTempDirectory("chats").toFile()
        val store = ChatStore(dir)
        val first = store.create()
        repeat(ChatStore.MAX_CHATS - 1) { store.create() }
        try {
            store.create()
            fail("an 11th chat should be refused")
        } catch (_: TooManyChatsException) {
        }
        store.update(first.id) { it.copy(messages = it.messages + io.github.nolanbetter.phoenix.data.ChatMessage(role = "user", text = "hi")) }
        assertEquals(first.id, store.chats.value.first().id) // newest first
        store.rename(first.id, "  My chat  ")
        store.delete(store.chats.value.last().id)
        val reloaded = ChatStore(dir)
        assertEquals(ChatStore.MAX_CHATS - 1, reloaded.chats.value.size)
        val c = reloaded.get(first.id)!!
        assertEquals("My chat", c.title)
        assertTrue(c.named)
        assertEquals("hi", c.messages.single().text)
        assertFalse(dir.listFiles()!!.any { it.name.endsWith(".tmp") })
    }

    @Test
    fun titles() {
        assertEquals("Hello there", ChatStore.titleFrom("  Hello there \n second line"))
        val long = ChatStore.titleFrom("Can you explain how a rocket engine works when it is in space with no air")
        assertTrue(long.endsWith("…"))
        assertTrue(long.length <= 41)
        assertEquals("New chat", ChatStore.titleFrom("   "))
    }

    @Test
    fun bigDownloadsAskFirst() {
        val gb = 1_000_000_000L
        assertTrue(needsConfirm(3 * gb, 10 * gb)) // 30% of free space
        assertFalse(needsConfirm(2 * gb, 10 * gb)) // 20%
        assertEquals("2.6 GB", formatBytes(2_588_147_712))
        assertEquals("540 MB", formatBytes(540_000_000))
    }

    @Test
    fun graphicsChipChoice() {
        assertTrue(Device.gpuByDefault("Pixel 6 Pro"))
        assertTrue(Device.gpuByDefault("Pixel 9"))
        assertTrue(Device.gpuByDefault("Pixel 10a"))
        assertFalse(Device.gpuByDefault("Pixel 10 Pro"))
        assertNotNull(Device)
    }
}
