package com.kibootia.backend.rescheduling.application;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.audit.AuditTrail;
import com.kibootia.backend.platform.authorization.Authorization;
import com.kibootia.backend.platform.directory.UserDirectory;
import com.kibootia.backend.platform.directory.UserSummary;
import com.kibootia.backend.rescheduling.application.TicketHistoryEntry.Actor;

/**
 * The history of one ticket: its audit entries, oldest first, with the names of the people who acted. Who may read it is
 * decided by the policy, with the ticket's facts: {@code ticket-audit.view} for the people on the ticket and
 * {@code ticket-audit.view-in-scope} for the roles whose place covers its lecture, the same rules as seeing the ticket; and
 * {@code audit.view-all}, a plain permission of the Super Admin, for any ticket. Anyone else is told there is no such
 * ticket. A caller whose email address is not verified is refused before anything is looked up.
 *
 * <p>A review's reason is not in the audit log, which holds no free text; it is taken from the review the entry records,
 * matched by its reviewer and the time it was decided.
 */
@Service
public class TicketHistoryService {

	static final String TARGET_TYPE = "ticket";

	private static final String PREFIX = "rescheduling.ticket.";

	private static final String REVIEWED = "reviewed";

	/** How far apart a review's decision and its audit entry may be written; both are in one transaction. */
	private static final Duration SAME_ANSWER = Duration.ofMinutes(1);

	private final TicketStore tickets;

	private final TicketSupport support;

	private final Authorization authorization;

	private final AuditTrail trail;

	private final UserDirectory users;

	TicketHistoryService(TicketStore tickets, TicketSupport support, Authorization authorization, AuditTrail trail,
			UserDirectory users) {
		this.tickets = tickets;
		this.support = support;
		this.authorization = authorization;
		this.trail = trail;
		this.users = users;
	}

	@Transactional(readOnly = true)
	public List<TicketHistoryEntry> history(UUID id) {
		// Someone who has not verified their email address is told so, whatever ticket they ask about.
		this.authorization.requireVerified();
		Ticket ticket = this.support.load(id);
		if (!this.authorization.can(AcademicPermissions.AUDIT_VIEW_ALL)) {
			TicketFacts facts = this.support.facts(ticket);
			if (!this.authorization.can(AcademicPermissions.TICKET_AUDIT_VIEW, facts)
					&& !this.authorization.can(AcademicPermissions.TICKET_AUDIT_VIEW_IN_SCOPE, facts)) {
				throw TicketSupport.ticketNotFound();
			}
		}
		List<AuditTrail.Entry> entries = this.trail.entriesFor(TARGET_TYPE, id);
		Set<UUID> people = new LinkedHashSet<>();
		entries.forEach((entry) -> people.add(entry.actorId()));
		people.remove(AuditTrail.SYSTEM_ACTOR);
		Map<UUID, UserSummary> known = people.isEmpty() ? Map.of() : this.users.find(people);
		List<TicketReview> reviews = entries.stream().anyMatch((entry) -> REVIEWED.equals(event(entry)))
				? this.tickets.reviewsOf(id) : List.of();
		return entries.stream().map((entry) -> toEntry(entry, known, reviews)).toList();
	}

	private static TicketHistoryEntry toEntry(AuditTrail.Entry entry, Map<UUID, UserSummary> known,
			List<TicketReview> reviews) {
		String event = event(entry);
		TicketReview review = REVIEWED.equals(event) ? answerOf(entry, reviews) : null;
		UUID actorId = entry.actorId();
		Actor actor;
		String name = null;
		if (AuditTrail.SYSTEM_ACTOR.equals(actorId)) {
			actor = Actor.SYSTEM;
			actorId = null;
		}
		else if (known.containsKey(actorId)) {
			actor = Actor.USER;
			name = known.get(actorId).displayName();
		}
		else {
			actor = Actor.ERASED;
		}
		return new TicketHistoryEntry(entry.id(), entry.occurredAt(), event, actor, actorId, name,
				(review == null) ? null : review.revisionNo(), (review == null) ? null : review.reason(), entry.changes());
	}

	private static String event(AuditTrail.Entry entry) {
		String action = entry.action();
		return action.startsWith(PREFIX) ? action.substring(PREFIX.length()) : action.substring(action.lastIndexOf('.') + 1);
	}

	/** The review the entry records: the actor's answer decided closest to when the entry was written. */
	private static TicketReview answerOf(AuditTrail.Entry entry, List<TicketReview> reviews) {
		TicketReview closest = null;
		Duration best = SAME_ANSWER;
		for (TicketReview review : reviews) {
			if (review.decidedAt() == null || !review.reviewerUserId().equals(entry.actorId())) {
				continue;
			}
			Duration apart = Duration.between(review.decidedAt(), entry.occurredAt()).abs();
			if (apart.compareTo(best) <= 0) {
				best = apart;
				closest = review;
			}
		}
		return closest;
	}

}
