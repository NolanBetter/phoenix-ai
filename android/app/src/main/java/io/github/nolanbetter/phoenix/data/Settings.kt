package io.github.nolanbetter.phoenix.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsValues(
    /** "dark", "light" or "system". */
    val theme: String = "dark",
    /** The model chats use. */
    val modelId: String? = null,
    /** A system text-to-speech voice name, or null for the phone's default. */
    val voiceName: String? = null,
    val voiceSpeed: Float = 1f,
    /** null means "decide for this phone" (see [Device.gpuByDefault]). */
    val useGpu: Boolean? = null,
    val autoUpdate: Boolean = true,
    /** Whether the assistant (hold the power button) says its answers out loud when you talk to it. */
    val assistSpeaks: Boolean = true,
)

/** App settings, kept in SharedPreferences. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsValues> = _state.asStateFlow()
    val value: SettingsValues get() = _state.value

    fun update(change: (SettingsValues) -> SettingsValues) {
        synchronized(this) {
            val v = change(_state.value)
            prefs.edit()
                .putString("theme", v.theme)
                .putString("modelId", v.modelId)
                .putString("voiceName", v.voiceName)
                .putFloat("voiceSpeed", v.voiceSpeed)
                .putString("useGpu", v.useGpu?.toString())
                .putBoolean("autoUpdate", v.autoUpdate)
                .putBoolean("assistSpeaks", v.assistSpeaks)
                .apply()
            _state.value = v
        }
    }

    private fun load() = SettingsValues(
        theme = prefs.getString("theme", null)?.takeIf { it in setOf("dark", "light", "system") } ?: "dark",
        modelId = prefs.getString("modelId", null),
        voiceName = prefs.getString("voiceName", null),
        voiceSpeed = prefs.getFloat("voiceSpeed", 1f).coerceIn(0.7f, 1.5f),
        useGpu = prefs.getString("useGpu", null)?.toBooleanStrictOrNull(),
        autoUpdate = prefs.getBoolean("autoUpdate", true),
        assistSpeaks = prefs.getBoolean("assistSpeaks", true),
    )

    // Small values that aren't user settings.
    var gpuTrial: Boolean
        get() = prefs.getBoolean("gpuTrial", false)
        set(v) { prefs.edit().putBoolean("gpuTrial", v).commit() }

    var lastUpdateCheck: Long
        get() = prefs.getLong("lastUpdateCheck", 0)
        set(v) { prefs.edit().putLong("lastUpdateCheck", v).apply() }

    /** The version Phoenix was updating to, so it can say "updated" afterwards. */
    var updatingTo: String?
        get() = prefs.getString("updatingTo", null)
        set(v) { prefs.edit().putString("updatingTo", v).commit() }

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) { prefs.edit().putBoolean("onboarded", v).apply() }
}
