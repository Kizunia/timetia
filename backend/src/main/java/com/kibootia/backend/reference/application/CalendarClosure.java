package com.kibootia.backend.reference.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.kibootia.backend.reference.ClosureKind;

/**
 * Days the campus is closed to lectures (a holiday or an exam week) as the use cases see it (ADR 0004). It covers
 * {@code startDate} to {@code endDate}, both included, and holds for every department.
 */
public record CalendarClosure(UUID id, ClosureKind kind, String name, LocalDate startDate, LocalDate endDate, long version,
		Instant createdAt, Instant updatedAt) {

}
