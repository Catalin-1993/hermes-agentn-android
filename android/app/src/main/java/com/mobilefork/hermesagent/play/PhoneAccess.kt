package com.mobilefork.hermesagent.play

import com.mobilefork.hermesagent.BuildConfig

/**
 * Whether this build may see and touch the screen and read other apps' notifications. The Standard build
 * does not declare the two services for it, so Android cannot turn them on later either.
 */
object PhoneAccess {
    val available: Boolean get() = BuildConfig.HERMES_PHONE_ACCESS

    const val MISSING = "This is the Standard version of the app: it cannot see or touch the screen or read other apps' " +
        "notifications, and no setting turns that on. The person needs the Full version for this. Do not retry."

    /** The system actions that only lead to those two switches. */
    fun missingFor(systemAction: String, available: Boolean = this.available): Boolean =
        !available && systemAction in setOf("open_accessibility_settings", "open_notification_listener_settings")

    /** Of the screen tool, only opening an app works without them. */
    fun missingForScreen(action: String, available: Boolean = this.available): Boolean =
        !available && action !in setOf("open_app", "launch_app")

    /** The automation triggers that those two services set off. */
    fun missingForTrigger(trigger: String, available: Boolean = this.available): Boolean =
        !available && trigger in setOf("app_foreground", "notification_posted")
}
