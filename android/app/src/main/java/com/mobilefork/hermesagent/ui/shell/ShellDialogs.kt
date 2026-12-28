package com.mobilefork.hermesagent.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.mobilefork.hermesagent.ui.i18n.LocalShellStrings
import com.mobilefork.hermesagent.ui.theme.AlertDialog
import com.mobilefork.hermesagent.ui.theme.Button
import com.mobilefork.hermesagent.ui.theme.TextButton
import com.mobilefork.hermesagent.ui.theme.chosenInk
import com.mobilefork.hermesagent.ui.theme.sheetFieldGround
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Asks before something is done that cannot be taken back, or that the person should know about first. */
@Composable
internal fun ShellConfirm(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = "",
    dismiss: String = LocalShellStrings.current.cancel,
    /** Something goes away: the button that does it is red. */
    destructive: Boolean = false,
    confirmTag: String = "HermesConfirm",
    dismissTag: String = "HermesConfirmCancel",
    /** What the second button does, when it is an answer of its own and not only a way out. */
    onRefuse: () -> Unit = onDismiss,
) = AlertDialog(
    onDismissRequest = onDismiss,
    modifier = modifier,
    title = { Text(title) },
    text = if (text.isBlank()) null else ({ Text(text) }),
    stacked = confirm.length > 16 || dismiss.length > 16,
    confirmButton = {
        Button(
            onClick = onConfirm,
            modifier = Modifier.testTag(confirmTag),
            colors = if (destructive) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
        ) { Text(confirm) }
    },
    dismissButton = { TextButton(onClick = onRefuse, modifier = Modifier.testTag(dismissTag)) { Text(dismiss) } },
)

/** Picks a day from a month, in a sheet of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellDaySheet(title: String, from: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = from.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    ShellEntrySheet(title, onDismiss, "HermesDaySheet", footer = {
        ShellMainButton(LocalShellStrings.current.extra.pickDone, Modifier.testTag("HermesDayDone"), enabled = state.selectedDateMillis != null) {
            state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            onDismiss()
        }
    }) {
        DatePicker(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            title = null,
            headline = null,
            showModeToggle = false,
            colors = DatePickerDefaults.colors(
                containerColor = Color.Transparent,
                todayDateBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                todayContentColor = chosenInk(),
            ),
        )
    }
}

/** Picks a time on a clock face, in a sheet of its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellClockSheet(title: String, from: LocalTime, twentyFour: Boolean, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = from.hour, initialMinute = from.minute, is24Hour = twentyFour)
    ShellEntrySheet(title, onDismiss, "HermesClockSheet", footer = {
        ShellMainButton(LocalShellStrings.current.extra.pickDone, Modifier.testTag("HermesClockDone")) {
            onPick(LocalTime.of(state.hour, state.minute))
            onDismiss()
        }
    }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TimePicker(
                state = state,
                colors = TimePickerDefaults.colors(
                    clockDialColor = sheetFieldGround(),
                    containerColor = Color.Transparent,
                    timeSelectorUnselectedContainerColor = sheetFieldGround(),
                    timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    timeSelectorSelectedContentColor = chosenInk(),
                    periodSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    periodSelectorSelectedContentColor = chosenInk(),
                    periodSelectorBorderColor = Color.Transparent,
                ),
            )
        }
    }
}
