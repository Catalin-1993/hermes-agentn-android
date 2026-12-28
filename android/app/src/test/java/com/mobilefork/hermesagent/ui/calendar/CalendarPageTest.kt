package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.calendar.CalendarWeather
import com.mobilefork.hermesagent.calendar.EventReminders
import com.mobilefork.hermesagent.calendar.Repeat
import com.mobilefork.hermesagent.calendar.RepeatUnit
import com.mobilefork.hermesagent.calendar.occurrencesOf
import com.mobilefork.hermesagent.ui.brain.AgentDoor
import com.mobilefork.hermesagent.ui.theme.HermesTheme
import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xhdpi")
class CalendarPageTest {
    @get:Rule val compose = createComposeRule()
    private var events by mutableStateOf(emptyList<CalendarEvent>())
    private val asked = mutableListOf<String>()
    private val openedPages = mutableListOf<String>()
    private val today = LocalDate.now()

    @Before fun quiet() {
        // No forecast is fetched while testing.
        CalendarWeather.setShown(RuntimeEnvironment.getApplication(), false)
        EventReminders.openRequests.value = null
    }

    private fun event(title: String, hour: Int, day: LocalDate = today, repeat: Repeat? = null) =
        CalendarEvent(id = title, title = title, start = day.atTime(hour, 0), end = day.atTime(hour, 30), repeat = repeat)

    private fun open(vararg first: CalendarEvent) {
        events = first.toList()
        compose.setContent {
            HermesTheme {
                CalendarPage(
                    events = events,
                    onChange = { change -> events = events.toMutableList().also(change::applyTo) },
                    pageTitle = { id -> "Notes for $id".takeIf { _ -> id == "page-1" } },
                    onOpenPage = { id, _ -> openedPages += id },
                    onAddPage = { "page-1" },
                    door = AgentDoor(onAsk = { prompt, _ -> asked += prompt }, onWrite = { _, _ -> }),
                    onBack = {},
                )
            }
        }
    }

    private fun tap(tag: String) = compose.onAllNodesWithTag(tag).onFirst().performClick()

    @Test fun aTypedLineBecomesAnEventOnItsDay() {
        open()
        tap("HermesCalendarAdd")
        compose.onNodeWithTag("HermesEventTitle").performTextInput("Dentist tomorrow at 15:00")
        compose.onNodeWithTag("HermesEventSave").performClick()
        compose.waitForIdle()
        val made = events.single()
        assertEquals("Dentist", made.title)
        assertEquals(today.plusDays(1).atTime(15, 0), made.start)
        compose.onNodeWithText("Dentist").assertIsDisplayed()
    }

    @Test fun aDeletedEventCanBeBroughtBack() {
        open(event("Doctor", 9))
        tap("HermesCalendarEvent")
        compose.onNodeWithTag("HermesEventDelete").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(events.isEmpty())
        tap("HermesUndo")
        compose.waitForIdle()
        assertEquals(listOf("Doctor"), events.map { it.title })
    }

    @Test fun oneDayOfARepeatingEventIsDeletedOnItsOwn() {
        open(event("Gym", 18, repeat = Repeat(RepeatUnit.Daily)))
        tap("HermesCalendarEvent")
        compose.onNodeWithTag("HermesEventDelete").performScrollTo().performClick()
        assertEquals("it asks which ones first", 1, events.size)
        compose.mainClock.advanceTimeBy(800)
        tap("HermesReach_ThisDay")
        compose.waitForIdle()
        assertEquals(listOf(today.plusDays(1)), occurrencesOf(events, today, today.plusDays(1)).map { it.day })
    }

    @Test fun aReminderThatWasTappedOpensItsEventOnItsDay() {
        val day = today.plusDays(40)
        open(event("Visa interview", 11, day))
        EventReminders.openRequests.value = day to "Visa interview"
        compose.waitForIdle()
        compose.onNodeWithTag("HermesEventDetails").assertIsDisplayed()
        compose.onNodeWithTag("HermesEventEdit").assertIsDisplayed()
        assertEquals(null, EventReminders.openRequests.value)
    }

    @Test fun anEventGetsItsPageOnceAndTheAgentHearsAboutIt() {
        open(event("Pitch", 10))
        tap("HermesCalendarEvent"); tap("HermesEventPage")
        compose.waitForIdle()
        assertEquals("page-1", events.single().pageId)
        tap("HermesCalendarEvent"); tap("HermesEventPage")
        compose.waitForIdle()
        assertEquals(listOf("page-1", "page-1"), openedPages)
        tap("HermesCalendarEvent"); tap("HermesEventPrepare")
        assertTrue(asked.single().contains("Pitch") && asked.single().contains("page-1"))
    }

    @Test fun anotherMonthIsOneStepAwayAndTodayBringsBack() {
        open(event("Doctor", 9))
        tap("HermesCalendarNext")
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        compose.onNodeWithText(CalendarWords.month(today.plusMonths(1))).assertIsDisplayed()
        tap("HermesCalendarToday")
        compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        compose.onNodeWithTag("HermesCalendarDay_$today").assertIsSelected()
    }

    @Test fun aMonthIsAlwaysSixWeeksFromTheFirstDayOfTheWeek() {
        val days = monthDays(LocalDate.of(2027, 2, 14), DayOfWeek.MONDAY)
        assertEquals(42, days.size)
        assertEquals(LocalDate.of(2027, 2, 1), days.first())
        assertEquals(LocalDate.of(2027, 1, 31), monthDays(LocalDate.of(2027, 2, 14), DayOfWeek.SUNDAY).first())
        Span.entries.forEach { span ->
            val page = span.page(LocalDate.of(2026, 12, 26), DayOfWeek.MONDAY)
            assertEquals(page, span.page(span.start(page, DayOfWeek.MONDAY), DayOfWeek.MONDAY))
        }
    }

    @Test fun eventsThatMeetShareTheWidthAndOthersDoNot() {
        fun at(title: String, from: String, to: String) = CalendarEvent(id = title, title = title, start = today.atTime(java.time.LocalTime.parse(from)), end = today.atTime(java.time.LocalTime.parse(to)))
        val placed = placeOn(today, occurrencesOf(listOf(at("a", "09:00", "11:00"), at("b", "09:30", "10:00"), at("c", "10:00", "11:00"), at("d", "13:00", "14:00")), today, today)).associateBy { it.occurrence.event.title }
        assertEquals(listOf(0 to 2, 1 to 2, 1 to 2, 0 to 1), listOf("a", "b", "c", "d").map { placed.getValue(it).column to placed.getValue(it).columns })
    }
}
