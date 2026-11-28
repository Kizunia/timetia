package com.kibootia.backend.reference;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Days the whole campus holds no lectures, from {@code startDate} to {@code endDate}, both included: a holiday or an exam
 * week. A timetable is not published onto them and no lecture may be moved or added onto them.
 */
public record ClosureDetails(UUID id, ClosureKind kind, String name, LocalDate startDate, LocalDate endDate) {

	/** Whether the date is one of the closed days. */
	public boolean covers(LocalDate date) {
		return !date.isBefore(this.startDate) && !date.isAfter(this.endDate);
	}

}
