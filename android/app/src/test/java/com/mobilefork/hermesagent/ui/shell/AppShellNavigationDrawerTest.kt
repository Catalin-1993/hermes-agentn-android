package com.mobilefork.hermesagent.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class AppShellNavigationDrawerTest {
    @Test
    fun everySectionIsReachableFromTheBarSettingsOrALibraryTemplate() {
        val reachable = shellTabs() + shellAppsDestinations() + shellTemplateSections()

        assertEquals(AppSection.Hermes, shellTabs().first())
        // A template's page may also have its own button in the bar, as Goals does; a Settings page may not.
        assertEquals(emptySet<AppSection>(), shellTabs().toSet() intersect shellAppsDestinations().toSet())
        assertEquals(AppSection.entries.toSet(), reachable.toSet())
    }
}
