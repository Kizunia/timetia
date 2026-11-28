package com.kibootia.backend.rescheduling.application;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One thing that happened to a ticket, from its audit log: what, who and when.
 *
 * @param event the last part of the audit action, for example {@code created}, {@code submitted} or {@code reviewed}
 * @param actorUserId who did it; null when no user did (a job expired the ticket)
 * @param actorName their current name; null for the system and for a user Kibootia no longer holds
 * @param revisionNo the revision a review answered; null for every other event
 * @param reason the reason the reviewer gave; null when none was given, and for every other event
 * @param details the non-personal details recorded with the event, such as {@code from}, {@code to} and {@code decision}
 */
public record TicketHistoryEntry(UUID id, Instant occurredAt, String event, Actor actor, UUID actorUserId,
		String actorName, Integer revisionNo, String reason, Map<String, String> details) {

	/** Who acted. */
	public enum Actor {

		/** Work no user started: the expiry job, a conflict re-check after another ticket was applied. */
		SYSTEM,

		/** A user Kibootia still holds. */
		USER,

		/** A user Kibootia no longer holds. */
		ERASED

	}

}
