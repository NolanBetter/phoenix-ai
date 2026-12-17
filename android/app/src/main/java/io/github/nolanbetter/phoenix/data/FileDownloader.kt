package io.github.nolanbetter.phoenix.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class DownloadStoppedException : IOException("stopped")
class DamagedDownloadException : IOException("The download was damaged (its checksum didn't match). Please try again.")

/**
 * Downloads one big file with resume and a SHA-256 check. It writes to
 * `<dest>.part`, picks up where it left off after a pause or a dropped
 * connection, and only renames the file into place once it matches.
 *
 * Plain Java networking, so the tests can run it against a local server.
 */
class FileDownloader(
    private val userAgent: String,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val retryDelayMs: Long = 2000,
) {
    /**
     * @param onProgress bytes received so far (including bytes from before a resume).
     * @param onVerifying called before the final checksum check.
     * @throws DownloadStoppedException if [stopped] became true.
     */
    fun download(
        url: String,
        dest: File,
        size: Long,
        sha256: String?,
        stopped: () -> Boolean,
        onProgress: (Long) -> Unit,
        onVerifying: () -> Unit = {},
    ) {
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        if (part.length() > size) part.delete()

        // Hash what's already there, so a resumed download is still checked end to end.
        val have = longArrayOf(hashInto(part, digest, stopped))
        if (have[0] > 0) onProgress(have[0])

        var failures = 0
        var lastError: IOException? = null
        while (have[0] < size) {
            if (stopped()) throw DownloadStoppedException()
            val before = have[0]
            try {
                fetch(url, part, have, size, digest, stopped, onProgress)
            } catch (e: DownloadStoppedException) {
                throw e
            } catch (e: PermanentDownloadException) {
                throw e
            } catch (e: IOException) {
                if (stopped()) throw DownloadStoppedException()
                lastError = e
            }
            if (have[0] >= size) break
            // A dropped connection: resume, unless it keeps failing without progress.
            if (have[0] == before) {
                if (++failures > 5) throw lastError ?: IOException("The download keeps stopping. Check your connection and try again.")
            } else {
                failures = 0
            }
            if (part.length() != have[0]) {
                digest.reset()
                have[0] = hashInto(part, digest, stopped)
            }
            try {
                Thread.sleep(retryDelayMs * maxOf(1, failures))
            } catch (_: InterruptedException) {
                throw DownloadStoppedException()
            }
        }

        onVerifying()
        val got = digest.digest().joinToString("") { "%02x".format(it) }
        if (part.length() != size || (sha256 != null && !got.equals(sha256, ignoreCase = true))) {
            part.delete()
            throw DamagedDownloadException()
        }
        dest.delete()
        if (!part.renameTo(dest)) throw IOException("Couldn't save the downloaded file")
    }

    private fun hashInto(file: File, digest: MessageDigest, stopped: () -> Boolean): Long {
        if (!file.exists()) return 0
        var n = 0L
        file.inputStream().use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                if (stopped()) throw DownloadStoppedException()
                val r = input.read(buf)
                if (r < 0) break
                digest.update(buf, 0, r)
                n += r
            }
        }
        return n
    }

    /** One connection. Adds what it receives to [have][0] (and the part file and digest). */
    private fun fetch(
        url: String,
        part: File,
        have: LongArray,
        size: Long,
        digest: MessageDigest,
        stopped: () -> Boolean,
        onProgress: (Long) -> Unit,
    ) {
        var current = URL(url)
        var conn: HttpURLConnection
        var hops = 0
        // Follow redirects by hand so the Range header goes to the final server
        // (Hugging Face redirects to a download server with a signed address).
        while (true) {
            conn = open(current)
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 20_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", userAgent)
            if (have[0] > 0) conn.setRequestProperty("Range", "bytes=${have[0]}-")
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location") ?: throw IOException("The server sent a redirect without an address")
                conn.disconnect()
                current = URL(current, location)
                if (++hops > 8) throw IOException("Too many redirects")
                continue
            }
            when {
                code == 416 && have[0] == size -> return
                code == 206 -> {}
                code == 200 -> if (have[0] > 0) {
                    // The server ignored the range: start over.
                    have[0] = 0
                    digest.reset()
                    part.delete()
                }
                code == 404 || code == 401 || code == 403 || code == 410 ->
                    throw PermanentDownloadException("The download isn't available (HTTP $code)")
                else -> throw IOException("The server answered HTTP $code")
            }
            break
        }

        try {
            conn.inputStream.use { input ->
                FileOutputStream(part, have[0] > 0).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var lastReport = 0L
                    while (true) {
                        if (stopped()) throw DownloadStoppedException()
                        val n = try {
                            input.read(buf)
                        } catch (e: InterruptedIOException) {
                            if (stopped()) throw DownloadStoppedException() else throw e
                        }
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        have[0] += n
                        if (have[0] > size) {
                            part.delete()
                            throw PermanentDownloadException("The download is bigger than expected")
                        }
                        val now = System.nanoTime()
                        if (now - lastReport > 200_000_000L) {
                            lastReport = now
                            onProgress(have[0])
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        onProgress(have[0])
    }
}

class PermanentDownloadException(message: String) : IOException(message)
