package io.github.nolanbetter.phoenix.data

/**
 * The models Phoenix offers on phones. They're Google's Gemma 4 models in
 * LiteRT-LM format, made to run on phones. Each is pinned to a Hugging Face
 * revision and checked against its SHA-256 after downloading. These are the
 * same files Google's AI Edge Gallery app uses with this engine version.
 */
data class PhoneModel(
    val id: String,
    val name: String,
    val maker: String,
    val blurb: String,
    val repo: String,
    val revision: String,
    val file: String,
    val size: Long,
    val sha256: String,
    /** Phone memory it needs to run well, in GB. */
    val ramGb: Int,
    /** How many tokens of conversation it keeps in mind. */
    val contextTokens: Int,
    val recommended: Boolean,
    val license: String,
) {
    val url: String get() = "https://huggingface.co/$repo/resolve/$revision/$file"
    val page: String get() = "https://huggingface.co/$repo"
}

object Catalog {
    val models = listOf(
        PhoneModel(
            id = "gemma-4-e2b",
            name = "Gemma 4 E2B",
            maker = "Google",
            blurb = "Quick and capable. The best fit for most phones, and easy on the battery.",
            repo = "litert-community/gemma-4-E2B-it-litert-lm",
            revision = "6e5c4f1e395deb959c494953478fa5cec4b8008f",
            file = "gemma-4-E2B-it.litertlm",
            size = 2_588_147_712,
            sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
            ramGb = 8,
            contextTokens = 4096,
            recommended = true,
            license = "Apache 2.0",
        ),
        PhoneModel(
            id = "gemma-4-e4b",
            name = "Gemma 4 E4B",
            maker = "Google",
            blurb = "Smarter answers, but about twice as slow and harder on the battery.",
            repo = "litert-community/gemma-4-E4B-it-litert-lm",
            revision = "28299f30ee4d43294517a4ac93abd6163412f07f",
            file = "gemma-4-E4B-it.litertlm",
            size = 3_659_530_240,
            sha256 = "0b2a8980ce155fd97673d8e820b4d29d9c7d99b8fa6806f425d969b145bd52e0",
            ramGb = 12,
            contextTokens = 4096,
            recommended = false,
            license = "Apache 2.0",
        ),
    )

    val default: PhoneModel get() = models.first { it.recommended }

    fun find(id: String?): PhoneModel? = models.firstOrNull { it.id == id }
}
