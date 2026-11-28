package com.kibootia.backend.timetable.application;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.kibootia.backend.timetable.LectureSlot;

/**
 * Where the dated lectures are kept. The use cases depend on this port, never on JPA (ADR 0003). Only active lectures are
 * ever returned; a lecture a later version replaced stays in the table, marked superseded, and is not seen. A cancelled
 * lecture is active: it is shown, marked, until the term ends.
 */
public interface OccurrenceStore {

	/** Stores the lectures, as the base timetable has them, and returns them in the same order. */
	List<Occurrence> insertAll(List<NewOccurrence> occurrences);

	/**
	 * The division's active lectures whose base date is from {@code from} up to but not including {@code toExclusive}, which a
	 * version that takes effect in that range replaces. They are locked until the end of the transaction and read as they are
	 * committed now, so no change can be made to one between this answer and {@link #supersede}.
	 */
	Replaceable lockReplaceable(UUID divisionId, LocalDate from, LocalDate toExclusive);

	/** Marks the lectures superseded, because a new version replaces them. */
	void supersede(List<UUID> ids);

	/**
	 * What a new version would replace.
	 *
	 * @param ids every lecture it would replace
	 * @param changed how many of them it must not discard: a lecture of the weekly timetable with a change laid over it, or
	 *        an extra lecture that has not been cancelled
	 */
	record Replaceable(List<UUID> ids, long changed) {

	}

	Optional<Occurrence> find(UUID id);

	/** The active lectures that this timetable entry produced, from this base date on, in date order. */
	List<Occurrence> findOfEntryFrom(UUID entryId, LocalDate baseDate);

	/** The active lectures among these IDs. */
	List<Occurrence> findAll(Collection<UUID> ids);

	/** Like {@link #findAll}, but locks the lectures until the end of the transaction, in a fixed order, so changes queue. */
	List<Occurrence> lockAll(Collection<UUID> ids);

	/** Stores a lecture that a ticket creates, with no timetable entry behind it, and records the ticket. */
	Occurrence insertExtra(NewOccurrence occurrence, UUID ticketId);

	/** Moves the lecture to the slot and records the ticket. */
	Occurrence move(UUID id, LectureSlot slot, UUID ticketId);

	/** Cancels the lecture and records the ticket. */
	Occurrence cancel(UUID id, UUID ticketId);

	/**
	 * Puts the lecture back at the slot with the faculty member teaching it, not cancelled. It then shows as changed by
	 * {@code previousTicketId}, the ticket whose change it carried before the one being undone. With none, it is unchanged if
	 * that is how the base timetable has it, and otherwise (always, for an extra lecture) shows as changed by
	 * {@code ticketId}.
	 */
	Occurrence restore(UUID id, LectureSlot slot, UUID facultyId, UUID ticketId, UUID previousTicketId);

	/** Puts another faculty member in front of the lecture, without moving it. */
	Occurrence reassign(UUID id, UUID facultyId, UUID ticketId);

	/** A page of the active lectures the query allows, in date and time order unless the page asks otherwise. */
	Page<Occurrence> search(OccurrenceQuery query, Pageable pageable);

}
