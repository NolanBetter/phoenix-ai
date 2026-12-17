package io.github.nolanbetter.phoenix.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GhAsset(
    val name: String,
    @SerialName("browser_download_url") val url: String,
    val size: Long = 0,
    /** "sha256:<hex>", which GitHub adds to release files. */
    val digest: String? = null,
)

@Serializable
data class GhRelease(
    @SerialName("tag_name") val tag: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GhAsset> = emptyList(),
)

/** A release that has an Android app in it. */
data class AppRelease(
    val version: String,
    val notes: String,
    val apk: GhAsset,
    /** The .sha256 file next to the APK, if there is one. */
    val checksum: GhAsset?,
)

object Releases {
    private val apkName = Regex("""^PhoenixAI-([0-9][0-9A-Za-z.\-]*)\.apk$""")
    private val hex64 = Regex("^[a-fA-F0-9]{64}$")

    /**
     * The Android app in a release: `PhoenixAI-<version>.apk`, next to the
     * Windows installer `PhoenixAI-Setup-<version>.exe`.
     */
    fun androidApp(r: GhRelease): AppRelease? {
        if (r.draft || r.prerelease) return null
        val apk = r.assets.firstOrNull { apkName.matches(it.name) } ?: return null
        val checksum = r.assets.firstOrNull { it.name == apk.name + ".sha256" }
        return AppRelease(r.tag.removePrefix("v"), r.body.orEmpty().trim(), apk, checksum)
    }

    /** The expected SHA-256 from GitHub's digest or a .sha256 file's text ("<hex>  <name>"). */
    fun expectedSha256(apk: GhAsset, checksumText: String?): String? {
        apk.digest?.removePrefix("sha256:")?.takeIf { hex64.matches(it) }?.let { return it.lowercase() }
        val first = checksumText?.trim()?.split(Regex("\\s+"))?.firstOrNull()
        return first?.takeIf { hex64.matches(it) }?.lowercase()
    }
}

object Versions {
    /** Compares "0.5.0" with "0.10.1" numerically. Anything after "-" is ignored. */
    fun compare(a: String, b: String): Int {
        fun parts(v: String) = v.removePrefix("v").substringBefore('-').split('.').map { p ->
            p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun newer(candidate: String, current: String) = compare(candidate, current) > 0
}
