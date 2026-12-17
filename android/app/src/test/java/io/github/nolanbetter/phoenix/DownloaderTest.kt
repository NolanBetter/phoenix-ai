package io.github.nolanbetter.phoenix

import com.sun.net.httpserver.HttpServer
import io.github.nolanbetter.phoenix.data.DamagedDownloadException
import io.github.nolanbetter.phoenix.data.DownloadStoppedException
import io.github.nolanbetter.phoenix.data.FileDownloader
import io.github.nolanbetter.phoenix.data.PermanentDownloadException
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

class DownloaderTest {
    private val data = Random(7).nextBytes(3_000_000)
    private val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    private lateinit var server: HttpServer
    private lateinit var dir: File
    private val requests = AtomicInteger()
    private val ranges = mutableListOf<String?>()
    /** When > 0, the server sends this many bytes and then drops the connection, once. */
    @Volatile private var dropAfter = 0
    @Volatile private var ignoreRange = false

    private val base get() = "http://127.0.0.1:${server.address.port}"
    private val downloader = FileDownloader("test", retryDelayMs = 10)

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("dl").toFile()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        // Like Hugging Face: the file address redirects to a download server.
        server.createContext("/model") { ex ->
            ex.responseHeaders.add("Location", "/cdn/model.bin?sig=1")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/cdn") { ex ->
            requests.incrementAndGet()
            val range = ex.requestHeaders.getFirst("Range")
            synchronized(ranges) { ranges += range }
            val from = if (range != null && !ignoreRange) range.removePrefix("bytes=").removeSuffix("-").toInt() else 0
            val body = data.copyOfRange(from, data.size)
            ex.sendResponseHeaders(if (from > 0) 206 else 200, body.size.toLong())
            val limit = dropAfter
            ex.responseBody.use { out ->
                if (limit > 0) {
                    dropAfter = 0
                    out.write(body, 0, minOf(limit, body.size))
                    out.flush()
                    ex.close() // drop the connection early
                    return@createContext
                }
                out.write(body)
            }
        }
        server.createContext("/missing") { ex ->
            ex.sendResponseHeaders(404, -1)
            ex.close()
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
        dir.deleteRecursively()
    }

    @Test
    fun downloadsAndChecks() {
        val dest = File(dir, "m/model.bin")
        var last = 0L
        downloader.download("$base/model", dest, data.size.toLong(), sha, { false }, { last = it })
        assertArrayEquals(data, dest.readBytes())
        assertEquals(data.size.toLong(), last)
        assertFalse(File(dest.path + ".part").exists())
    }

    @Test
    fun resumesAfterADroppedConnection() {
        dropAfter = 1_000_000
        val dest = File(dir, "model.bin")
        downloader.download("$base/model", dest, data.size.toLong(), sha, { false }, {})
        assertArrayEquals(data, dest.readBytes())
        assertEquals(2, requests.get())
        assertTrue(ranges.last()!!.startsWith("bytes="))
    }

    @Test
    fun resumesFromAPausedDownload() {
        val dest = File(dir, "model.bin")
        File(dest.path + ".part").writeBytes(data.copyOfRange(0, 1_234_567))
        downloader.download("$base/model", dest, data.size.toLong(), sha, { false }, {})
        assertArrayEquals(data, dest.readBytes())
        assertEquals("bytes=1234567-", ranges.single())
    }

    @Test
    fun startsOverIfTheServerIgnoresTheRange() {
        ignoreRange = true
        val dest = File(dir, "model.bin")
        File(dest.path + ".part").writeBytes(data.copyOfRange(0, 1000))
        downloader.download("$base/model", dest, data.size.toLong(), sha, { false }, {})
        assertArrayEquals(data, dest.readBytes())
    }

    @Test
    fun aWrongChecksumDeletesTheFile() {
        val dest = File(dir, "model.bin")
        try {
            downloader.download("$base/model", dest, data.size.toLong(), "0".repeat(64), { false }, {})
            fail("should fail")
        } catch (_: DamagedDownloadException) {
        }
        assertFalse(dest.exists())
        assertFalse(File(dest.path + ".part").exists())
    }

    @Test
    fun stoppingKeepsThePartFile() {
        val dest = File(dir, "model.bin")
        var stop = false
        try {
            downloader.download("$base/model", dest, data.size.toLong(), sha, { stop }, { got -> if (got > 0) stop = true })
            fail("should stop")
        } catch (_: DownloadStoppedException) {
        }
        assertFalse(dest.exists())
    }

    @Test
    fun missingFilesFailRightAway() {
        try {
            downloader.download("$base/missing", File(dir, "x"), 10, null, { false }, {})
            fail("should fail")
        } catch (e: PermanentDownloadException) {
            assertTrue(e.message!!.contains("404"))
        }
    }
}
