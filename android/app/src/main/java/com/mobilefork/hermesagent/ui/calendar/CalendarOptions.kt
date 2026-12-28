package com.mobilefork.hermesagent.ui.calendar

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.mobilefork.hermesagent.R
import com.mobilefork.hermesagent.calendar.CalendarWeather
import com.mobilefork.hermesagent.calendar.PhoneCalendar
import com.mobilefork.hermesagent.calendar.WeatherPlace
import com.mobilefork.hermesagent.ui.shell.ShellActionRow
import com.mobilefork.hermesagent.ui.shell.ShellChevron
import com.mobilefork.hermesagent.ui.shell.ShellChoiceRow
import com.mobilefork.hermesagent.ui.shell.ShellGroup
import com.mobilefork.hermesagent.ui.shell.ShellListRow
import com.mobilefork.hermesagent.ui.shell.ShellRowIcon
import com.mobilefork.hermesagent.ui.shell.ShellRowValue
import com.mobilefork.hermesagent.ui.shell.ShellSearchField
import com.mobilefork.hermesagent.ui.shell.ShellSheet
import com.mobilefork.hermesagent.ui.shell.ShellSheetHeader
import com.mobilefork.hermesagent.ui.shell.ShellSheetPages
import com.mobilefork.hermesagent.ui.shell.ShellSwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the calendar shows besides its own events, and the ways in and out of it. */
@Composable
internal fun CalendarOptions(startOnWeather: Boolean, onPlanDay: () -> Unit, onImport: () -> Unit, onExport: () -> Unit, onChanged: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var weather by rememberSaveable { mutableStateOf(startOnWeather) }
    var phone by remember { mutableStateOf(PhoneCalendar.isShown(context)) }
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        PhoneCalendar.setShown(context, allowed)
        phone = allowed
        onChanged()
    }
    ShellSheet(onDismiss, "HermesCalendarOptions") {
        ShellSheetPages(weather, depth = { if (it) 1 else 0 }) { onWeather ->
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (onWeather) {
                    WeatherChoice(onBack = { weather = false }, onChanged = onChanged)
                    return@Column
                }
                ShellSheetHeader(CalendarWords.title)
                ShellGroup {
                    ShellActionRow(CalendarWords.planDay, R.drawable.ic_menu_sparkle, Modifier.testTag("HermesCalendarPlanDay"), onClick = onPlanDay)
                    if (PhoneCalendar.available(context)) {
                        ShellSwitchRow(
                            CalendarWords.phoneCalendars, phone,
                            { on ->
                                if (on && !PhoneCalendar.allowed(context)) {
                                    askCalendar.launch(Manifest.permission.READ_CALENDAR)
                                } else {
                                    PhoneCalendar.setShown(context, on)
                                    phone = on
                                    onChanged()
                                }
                            },
                            subtitle = CalendarWords.phoneCalendarsNote,
                            switchTag = "HermesCalendarPhone",
                            leading = { ShellRowIcon(R.drawable.ic_tab_calendar) },
                        )
                    }
                    ShellListRow(
                        CalendarWords.weather,
                        Modifier.testTag("HermesCalendarWeatherPlace"),
                        onClick = { weather = true },
                        leading = { ShellRowIcon(R.drawable.ic_topic_weather) },
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                ShellRowValue(if (CalendarWeather.isShown(context)) CalendarWeather.place(context).name else CalendarWords.off)
                                ShellChevron()
                            }
                        },
                    )
                    ShellActionRow(CalendarWords.import, R.drawable.ic_action_file, Modifier.testTag("HermesCalendarImport"), subtitle = CalendarWords.importNote, onClick = onImport)
                    ShellActionRow(CalendarWords.export, R.drawable.ic_agent_share, Modifier.testTag("HermesCalendarExport"), onClick = onExport)
                }
            }
        }
    }
}

@Composable
private fun WeatherChoice(onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(CalendarWeather.isShown(context)) }
    var follows by remember { mutableStateOf(CalendarWeather.followsPhone(context)) }
    var place by remember { mutableStateOf(CalendarWeather.place(context)) }
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf(emptyList<WeatherPlace>()) }
    fun choose(next: WeatherPlace, follow: Boolean) {
        CalendarWeather.choose(context, next, follow)
        place = next
        follows = follow
        query = ""
        onChanged()
    }
    fun followPhone() {
        scope.launch {
            val here = withContext(Dispatchers.IO) { CalendarWeather.phonePlace(context) }
            choose(here ?: place, follow = true)
        }
    }
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { given -> if (given.values.any { it }) followPhone() }
    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            found = emptyList()
            return@LaunchedEffect
        }
        delay(350)
        found = withContext(Dispatchers.IO) { CalendarWeather.search(context, query) }
    }
    ShellSheetHeader(CalendarWords.weather, onBack = onBack)
    ShellGroup {
        ShellSwitchRow(CalendarWords.weatherShown, shown, { on ->
            CalendarWeather.setShown(context, on)
            shown = on
            onChanged()
        }, switchTag = "HermesCalendarWeatherShown")
    }
    if (shown) {
        ShellSearchField(query, { query = it }, CalendarWords.weatherSearch, "HermesCalendarWeatherSearch")
        ShellGroup {
            if (query.isBlank()) {
                ShellChoiceRow(CalendarWords.weatherHere, follows, {
                    if (CalendarWeather.mayUseLocation(context)) followPhone() else askPlace.launch(CalendarWeather.LOCATION_PERMISSIONS)
                }, subtitle = if (follows) place.name else CalendarWords.weatherHereNote)
                if (!follows) ShellChoiceRow(place.name, true, {})
            }
            found.forEach { ShellChoiceRow(it.name, false, { choose(it, follow = false) }, subtitle = it.note) }
        }
    }
}
