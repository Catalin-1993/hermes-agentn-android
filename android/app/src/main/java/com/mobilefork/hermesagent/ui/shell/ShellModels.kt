package com.mobilefork.hermesagent.ui.shell

import androidx.annotation.DrawableRes
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.ui.i18n.HermesStrings

enum class AppSection(
    @DrawableRes val iconRes: Int,
) {
    Hermes(iconRes = R.drawable.ic_nav_agent),
    History(iconRes = R.drawable.ic_tab_history),
    Ideas(iconRes = R.drawable.ic_tab_ideas),
    Hub(iconRes = R.drawable.ic_tab_apps),
    // label = "Accounts"
    Accounts(iconRes = R.drawable.ic_nav_accounts),
    // label = "Provider Portal"
    NousPortal(iconRes = R.drawable.ic_nav_portal),
    Device(iconRes = R.drawable.ic_nav_device),
    Kanban(iconRes = R.drawable.ic_nav_kanban),
    Terminal(iconRes = R.drawable.ic_nav_device),
    Settings(iconRes = R.drawable.ic_nav_settings);

    fun label(strings: HermesStrings): String {
        return when (this) {
            Hermes -> strings.sectionHermes
            History -> strings.history
            Ideas -> "Ideas"
            Hub -> "Shortcuts"
            Accounts -> strings.sectionAccounts
            NousPortal -> strings.sectionPortal
            Device -> strings.sectionDevice
            Kanban -> strings.sectionKanban()
            Terminal -> strings.sectionTerminal()
            Settings -> strings.sectionSettings
        }
    }

    fun navigationLabel(strings: HermesStrings): String {
        return when (this) {
            Device -> when (strings.language) {
                com.mobilefork.hermesagent.ui.i18n.AppLanguage.SPANISH -> "Equipo"
                com.mobilefork.hermesagent.ui.i18n.AppLanguage.PORTUGUESE -> "Aparelho"
                com.mobilefork.hermesagent.ui.i18n.AppLanguage.FRENCH -> "Appareil"
                else -> label(strings)
            }
            Kanban -> strings.sectionKanban()
            Terminal -> label(strings)
            else -> label(strings)
        }
    }

    fun title(strings: HermesStrings): String {
        return when (this) {
            Hermes -> strings.sectionHermes
            History -> strings.history
            Ideas -> "Ideas"
            Hub -> "Shortcuts"
            Accounts -> strings.sectionAccounts
            NousPortal -> strings.portalTitle
            Device -> strings.sectionDevice
            Kanban -> navigationLabel(strings)
            Terminal -> navigationLabel(strings)
            Settings -> strings.sectionSettings
        }
    }

    fun subtitle(strings: HermesStrings): String {
        return when (this) {
            Hermes -> strings.subtitleHermes
            History, Ideas, Hub -> ""
            Accounts -> strings.subtitleAccounts
            NousPortal -> strings.subtitlePortal
            Device -> strings.subtitleDevice
            Kanban -> strings.subtitleKanban()
            Terminal -> strings.subtitleTerminal()
            Settings -> strings.subtitleSettings
        }
    }
}

data class ShellActionItem(
    val label: String,
    val description: String = "",
    @DrawableRes val iconRes: Int,
    /** Takes something away for good, so it is written in the error colour. */
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)
