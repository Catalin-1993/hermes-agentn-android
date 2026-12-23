package com.mobilefork.hermesagent.play

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAccessTest {
    @Test
    fun theStandardBuildRefusesOnlyWhatNeedsTheTwoAccesses() {
        assertTrue(PhoneAccess.missingFor("open_accessibility_settings", available = false))
        assertTrue(PhoneAccess.missingFor("open_notification_listener_settings", available = false))
        assertFalse(PhoneAccess.missingFor("open_wifi_settings", available = false))
        assertTrue(PhoneAccess.missingForScreen("snapshot", available = false))
        assertTrue(PhoneAccess.missingForScreen("", available = false))
        assertFalse(PhoneAccess.missingForScreen("open_app", available = false))
        assertTrue(PhoneAccess.missingForTrigger("notification_posted", available = false))
        assertTrue(PhoneAccess.missingForTrigger("app_foreground", available = false))
        assertFalse(PhoneAccess.missingForTrigger("time", available = false))
    }

    @Test
    fun theFullBuildRefusesNothing() {
        assertFalse(PhoneAccess.missingFor("open_accessibility_settings", available = true))
        assertFalse(PhoneAccess.missingForScreen("snapshot", available = true))
        assertFalse(PhoneAccess.missingForTrigger("notification_posted", available = true))
    }
}
