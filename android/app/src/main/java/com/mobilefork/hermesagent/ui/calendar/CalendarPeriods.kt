package com.mobilefork.hermesagent.ui.calendar

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

/** The day a week begins with where the person lives. */
internal fun firstDayOfWeek(locale: Locale = Locale.getDefault()): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

internal fun LocalDate.weekStart(first: DayOfWeek): LocalDate = with(TemporalAdjusters.previousOrSame(first))

/** The six weeks a month is shown in, always as many, so that nothing jumps from one month to the next. */
internal fun monthDays(month: LocalDate, first: DayOfWeek): List<LocalDate> {
    val from = month.withDayOfMonth(1).weekStart(first)
    return List(42) { from.plusDays(it.toLong()) }
}

/** How much of the calendar one page shows, and how pages and days answer to each other. */
internal enum class Span {
    Month, Week, Day;

    private fun origin(first: DayOfWeek): LocalDate = LocalDate.of(1970, 1, 1).let { if (this == Week) it.weekStart(first) else it }

    fun page(day: LocalDate, first: DayOfWeek): Int = when (this) {
        Month -> ChronoUnit.MONTHS.between(origin(first), day.withDayOfMonth(1))
        Week -> ChronoUnit.WEEKS.between(origin(first), day.weekStart(first))
        Day -> ChronoUnit.DAYS.between(origin(first), day)
    }.toInt().coerceIn(0, PAGES - 1)

    /** The first day the page shows. */
    fun start(page: Int, first: DayOfWeek): LocalDate = origin(first).let {
        when (this) {
            Month -> it.plusMonths(page.toLong())
            Week -> it.plusWeeks(page.toLong())
            Day -> it.plusDays(page.toLong())
        }
    }

    /** The day chosen after moving to [page]: today where the page has it, else the same weekday, or a month's first. */
    fun dayOn(page: Int, first: DayOfWeek, before: LocalDate, today: LocalDate = LocalDate.now()): LocalDate = when {
        page(today, first) == page -> today
        this == Week -> start(page, first).plusDays(ChronoUnit.DAYS.between(before.weekStart(first), before))
        else -> start(page, first)
    }

    companion object {
        const val PAGES = 60_000
    }
}

/** Months, weeks or days side by side; a swipe goes to the next, and [day] chosen elsewhere brings its page here. */
@Composable
internal fun PeriodPager(span: Span, day: LocalDate, first: DayOfWeek, onDay: (LocalDate) -> Unit, modifier: Modifier = Modifier, content: @Composable (LocalDate) -> Unit) {
    val pager = rememberPagerState(initialPage = span.page(day, first)) { Span.PAGES }
    val chosen by rememberUpdatedState(day)
    val choose by rememberUpdatedState(onDay)
    LaunchedEffect(day, span) {
        val page = span.page(day, first)
        if (page == pager.currentPage && !pager.isScrollInProgress) return@LaunchedEffect
        if (abs(page - pager.currentPage) > 1) pager.scrollToPage(page) else pager.animateScrollToPage(page)
    }
    LaunchedEffect(pager, span) {
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != span.page(chosen, first) && !pager.isScrollInProgress) choose(span.dayOn(page, first, chosen))
        }
    }
    HorizontalPager(pager, modifier, key = { it }) { content(span.start(it, first)) }
}
