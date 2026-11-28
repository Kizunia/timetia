package com.kibootia.backend.reference.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.kibootia.backend.reference.ClosureKind;

/**
 * Where the campus's closed days (holidays and exam weeks) are kept. The use cases depend on this port, never on JPA (ADR
 * 0003). Reads and writes act on the current tenant's live rows.
 */
public interface CalendarClosureStore {

	CalendarClosure insert(ClosureKind kind, String name, LocalDate startDate, LocalDate endDate);

	Optional<CalendarClosure> find(UUID id);

	/**
	 * A page of the closures that share at least one day with {@code from} to {@code to}, both included; a null bound is
	 * open on that side.
	 */
	Page<CalendarClosure> search(LocalDate from, LocalDate to, Pageable pageable);

	/** Every closure that shares at least one day with {@code from} to {@code to}, both included, earliest first. */
	List<CalendarClosure> overlapping(LocalDate from, LocalDate to);

	void delete(UUID id);

	boolean exists(UUID id);

}
