package com.kibootia.backend.timetable.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Expands a weekly lecture into the dates it falls on. */
public final class WeeklyDates {

	private WeeklyDates() {
	}

	/**
	 * Every date from {@code from} to {@code to}, both included, that falls on the given day of the week
	 * (1 for Monday to 7 for Sunday), in order. Empty when the range is empty or contains no such day.
	 */
	public static List<LocalDate> of(int isoDayOfWeek, LocalDate from, LocalDate to) {
		return of(isoDayOfWeek, from, to, Set.of());
	}

	/**
	 * As {@link #of(int, LocalDate, LocalDate)}, leaving out the dates the campus is closed: a holiday or a day of an exam
	 * week has no lecture.
	 */
	public static List<LocalDate> of(int isoDayOfWeek, LocalDate from, LocalDate to, Set<LocalDate> closed) {
		List<LocalDate> dates = new ArrayList<>();
		if (to.isBefore(from)) {
			return dates;
		}
		DayOfWeek day = DayOfWeek.of(isoDayOfWeek);
		for (LocalDate date = from.with(TemporalAdjusters.nextOrSame(day)); !date.isAfter(to); date = date.plusWeeks(1)) {
			if (!closed.contains(date)) {
				dates.add(date);
			}
		}
		return dates;
	}

	/**
	 * The days from {@code from} to {@code to}, both included, that fall in any of the closed ranges. A range is
	 * clipped to {@code from} and {@code to}, so a long one costs no more than the dates asked about.
	 */
	public static Set<LocalDate> closedDays(List<Range> ranges, LocalDate from, LocalDate to) {
		Set<LocalDate> days = new HashSet<>();
		for (Range range : ranges) {
			LocalDate first = range.first().isBefore(from) ? from : range.first();
			LocalDate last = range.last().isAfter(to) ? to : range.last();
			for (LocalDate date = first; !date.isAfter(last); date = date.plusDays(1)) {
				days.add(date);
			}
		}
		return days;
	}

	/** The days from {@code first} to {@code last}, both included. */
	public record Range(LocalDate first, LocalDate last) {

	}

}
