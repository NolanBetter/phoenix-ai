package io.github.nolanbetter.phoenix.assist

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Being the phone's digital assistant, so holding the power button opens Phoenix. */
object AssistantRole {
    fun held(context: Context): Boolean = runCatching {
        val rm = context.getSystemService(RoleManager::class.java)
        rm.isRoleAvailable(RoleManager.ROLE_ASSISTANT) && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }.getOrDefault(false)

    /**
     * The settings screen where the person picks their assistant. Android
     * doesn't let apps ask for this role with a pop-up, so it's a trip to Settings.
     */
    fun settingsIntent(context: Context): Intent {
        val pm = context.packageManager
        return listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
        ).first { it.resolveActivity(pm) != null }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
