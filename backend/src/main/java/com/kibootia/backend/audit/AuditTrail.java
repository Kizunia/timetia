package com.kibootia.backend.audit;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The published read side of the audit log for one record (ADR 0046): what a module may show of the entries about a record it
 * owns, oldest first. It decides nothing about who may read them; the calling use case has already decided that the caller
 * may see the record's history. Entries older than the retention period have been purged and are not returned.
 */
public interface AuditTrail {

	/** The most entries returned for one record. */
	int MAX_ENTRIES = 500;

	/** The actor of work that no user started: a job, an event handler. */
	UUID SYSTEM_ACTOR = new UUID(0L, 0L);

	/** The caller's tenant's entries about the record, oldest first, at most {@link #MAX_ENTRIES}. */
	List<Entry> entriesFor(String targetType, UUID targetId);

	/**
	 * One entry as it was written. People are user IDs only; the caller looks up the names to show.
	 *
	 * @param actorId who did it, or {@link #SYSTEM_ACTOR}
	 * @param action the action code, for example {@code rescheduling.ticket.submitted}
	 * @param changes the non-personal details recorded with it
	 * @param outcome {@link AuditEntry#SUCCESS} or a failure code
	 */
	record Entry(UUID id, Instant occurredAt, UUID actorId, String action, Map<String, String> changes, String outcome) {

	}

}
