package com.kibootia.backend.audit.application;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.audit.AuditTrail;
import com.kibootia.backend.platform.authorization.NoAuthorization;

/** Reads the entries about one record for the module that owns it (ADR 0046). */
@Service
class AuditTrailService implements AuditTrail {

	/** Oldest first; entries written in one transaction share a time, and their UUIDv7 IDs keep the order they were written. */
	private static final Sort OLDEST_FIRST = Sort.by(Sort.Direction.ASC, "occurredAt").and(Sort.by(Sort.Direction.ASC, "id"));

	private final AuditEntryStore store;

	AuditTrailService(AuditEntryStore store) {
		this.store = store;
	}

	@Override
	@Transactional(readOnly = true)
	@NoAuthorization("the owning module's use case has already decided that the caller may see this record's history")
	public List<Entry> entriesFor(String targetType, UUID targetId) {
		AuditEntryStore.Filter filter = new AuditEntryStore.Filter(null, null, targetType, targetId, null, null);
		return this.store.search(filter, PageRequest.of(0, MAX_ENTRIES, OLDEST_FIRST))
			.map((entry) -> new Entry(entry.id(), entry.occurredAt(), entry.actorId(), entry.action(), entry.changes(),
					entry.outcome()))
			.getContent();
	}

}
