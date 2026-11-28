package com.kibootia.backend.rescheduling.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.audit.AuditEntry;
import com.kibootia.backend.audit.AuditLog;
import com.kibootia.backend.platform.authorization.Authorization;
import com.kibootia.backend.platform.errors.ApiException;
import com.kibootia.backend.platform.errors.ApiFieldError;
import com.kibootia.backend.platform.errors.ProblemCodes;
import com.kibootia.backend.rescheduling.application.Progress.Outcome;
import com.kibootia.backend.rescheduling.TicketChanged;
import com.kibootia.backend.rescheduling.domain.ApprovalPath;
import com.kibootia.backend.rescheduling.domain.ChangeOperation;
import com.kibootia.backend.rescheduling.domain.ReviewStatus;
import com.kibootia.backend.rescheduling.domain.ReviewerCapacity;
import com.kibootia.backend.rescheduling.domain.Reviews;
import com.kibootia.backend.rescheduling.domain.Reviews.Verdict;
import com.kibootia.backend.rescheduling.domain.TicketType;
import com.kibootia.backend.rescheduling.domain.TicketStatus;
import com.kibootia.backend.timetable.LectureCalendar;
import com.kibootia.backend.timetable.LectureView;

/**
 * The review of a ticket (approval model). The author may send a draft to any combination of people for review instead of
 * applying it; each answers, and the ticket is applied when everyone has answered and nobody rejected it. One rejection
 * rejects it at once. A rejected ticket is edited and sent again, or the author takes the rejection to the HOD.
 *
 * <p>Who may answer is the policy's: the person must have been asked, for this ticket in its current revision, and hold the
 * review or reject permission for the lecture (a CR for a theory lecture of the division, a BR for a lab or tutorial of the
 * batch, an HOD of the department, a faculty member anywhere). Asking someone in a capacity they do not hold changes
 * nothing. The state rules are this class's: a ticket is answered only while it is under review, and a lecture that has
 * started expires the ticket.
 */
@Service
public class TicketReviewService {

	public static final String NOT_IN_REVIEW = "rescheduling.ticket_not_in_review";

	public static final String NOT_REJECTED = "rescheduling.ticket_not_rejected";

	public static final String ALREADY_DECIDED = "rescheduling.review_already_decided";

	/** What a reviewer may answer. */
	public enum Decision {

		APPROVE(ReviewStatus.APPROVED), REJECT(ReviewStatus.REJECTED), ACKNOWLEDGE(ReviewStatus.ACKNOWLEDGED);

		private final ReviewStatus status;

		Decision(ReviewStatus status) {
			this.status = status;
		}

		ReviewStatus status() {
			return this.status;
		}

	}

	private final TicketStore tickets;

	private final LectureCalendar calendar;

	private final Authorization authorization;

	private final AuditLog auditLog;

	private final Clock clock;

	private final TicketSupport support;

	private final TicketApplier applier;

	private final TicketNotices notices;

	TicketReviewService(TicketStore tickets, LectureCalendar calendar, Authorization authorization, AuditLog auditLog,
			Clock clock, TicketSupport support, TicketApplier applier, TicketNotices notices) {
		this.notices = notices;
		this.tickets = tickets;
		this.calendar = calendar;
		this.authorization = authorization;
		this.auditLog = auditLog;
		this.clock = clock;
		this.support = support;
		this.applier = applier;
	}

	/**
	 * Sends a draft for review by these people. A ticket with a conflict can still be sent, like a pull request with merge
	 * conflicts: the review goes on, and the ticket cannot be applied while the conflict stands.
	 */
	@Transactional
	public Progress submit(UUID id, List<ReviewerRequest> reviewers) {
		Ticket ticket = this.support.load(id);
		TicketFacts facts = this.support.facts(ticket);
		this.support.requireSeen(facts);
		this.authorization.require(AcademicPermissions.TICKETS_EDIT_OWN, facts);
		if (ticket.status() != TicketStatus.DRAFT) {
			throw ApiException.conflict(TicketService.NOT_A_DRAFT, "Only a draft can be sent for review.");
		}
		this.support.requireAuthorMayStillRaise(ticket);
		boolean permanent = ticket.type() == TicketType.PERMANENT_CHANGE;
		// An HOD who raises a permanent change for their department approves it themselves; anyone else asks an HOD.
		boolean authorIsHod = permanent && this.authorization.can(AcademicPermissions.TICKETS_APPROVE_PERMANENT, facts);
		List<NewReview> asked = this.support.validatedReviewers(ticket, reviewers, authorIsHod, "reviewers");
		if (permanent && asked.stream().noneMatch((review) -> review.capacity() == ReviewerCapacity.HOD)) {
			throw invalid("reviewers", "hod_required", "A permanent change needs an HOD among the people asked.");
		}
		if (this.applier.due(ticket)) {
			return this.applier.expire(ticket);
		}
		requireLectureChangeable(ticket);
		this.tickets.insertReviews(id, ticket.revisionNo(), asked);
		Ticket submitted = this.tickets.update(ticket.submitted());
		this.notices.publish(TicketChanged.Kind.REVIEW_REQUESTED, submitted);
		this.auditLog.record(AuditEntry.of("rescheduling.ticket.submitted", "ticket", id)
			.withChange("from", ticket.status().name())
			.withChange("to", submitted.status().name())
			.withChange("reviewers", String.valueOf(asked.size())));
		return new Progress(Outcome.DONE, this.support.detail(submitted));
	}

	/**
	 * A requested reviewer answers. An approval or an acknowledgement may complete the review, in which case the ticket is
	 * applied in the same transaction, unless something is in the way, when it stays under review, flagged. It also stays
	 * under review when its author could no longer raise it, which the answer of a reviewer does not make up for. A rejection
	 * needs a reason and rejects the ticket at once. The ticket is held while an answer is recorded, so of two last answers
	 * given at once the second sees the first.
	 *
	 * @param expectedVersion the version of the ticket the reviewer read, or null not to ask
	 */
	@Transactional
	public Progress review(UUID id, Decision decision, String reason, Long expectedVersion) {
		Ticket ticket = this.support.loadForUpdate(id);
		TicketFacts facts = this.support.facts(ticket);
		this.support.requireSeen(facts);
		boolean rejecting = decision == Decision.REJECT;
		this.authorization.require(rejecting ? AcademicPermissions.TICKETS_REJECT : AcademicPermissions.TICKETS_REVIEW, facts);
		if (ticket.status() != TicketStatus.IN_REVIEW) {
			throw ApiException.conflict(NOT_IN_REVIEW, "The ticket is " + ticket.status().name().toLowerCase().replace('_', ' ')
					+ ", not under review.");
		}
		if (expectedVersion != null && ticket.version() != expectedVersion) {
			throw ApiException.conflict(TicketService.STALE_TICKET, "The ticket was changed after you read it. Read it again.");
		}
		if (rejecting && (reason == null || reason.isBlank())) {
			throw invalid("reason", "required", "A rejection says why.");
		}
		UUID me = this.authorization.currentUserId();
		TicketReview mine = this.support.currentReviews(ticket)
			.stream()
			.filter((review) -> review.reviewerUserId().equals(me))
			.findFirst()
			.orElseThrow(() -> new AccessDeniedException("You were not asked to review this ticket"));
		if (mine.status() != ReviewStatus.PENDING) {
			throw ApiException.conflict(ALREADY_DECIDED, "You have already answered this review.");
		}
		if (ticket.type() == TicketType.PERMANENT_CHANGE && mine.capacity() == ReviewerCapacity.HOD && !rejecting) {
			// Only an HOD of the place can approve a permanent change, and an HOD approves it or rejects it.
			if (decision == Decision.ACKNOWLEDGE) {
				throw invalid("decision", "approval_required", "An HOD approves or rejects a permanent change.");
			}
			this.authorization.require(AcademicPermissions.TICKETS_APPROVE_PERMANENT, facts);
		}
		if (this.applier.due(ticket)) {
			return this.applier.expire(ticket);
		}

		this.tickets.decide(mine.id(), decision.status(), (reason == null || reason.isBlank()) ? null : reason.strip(),
				this.clock.instant());
		this.auditLog.record(AuditEntry.of("rescheduling.ticket.reviewed", "ticket", id)
			.withChange("decision", decision.name())
			.withChange("capacity", mine.capacity().name()));
		if (rejecting) {
			Ticket rejected = this.tickets.update(ticket.rejected());
			this.notices.publish(TicketChanged.Kind.REVIEW_REJECTED, rejected);
			this.auditLog.record(AuditEntry.of("rescheduling.ticket.rejected", "ticket", id)
				.withChange("from", ticket.status().name())
				.withChange("to", rejected.status().name()));
			return new Progress(Outcome.DONE, this.support.detail(rejected));
		}
		if (decision == Decision.APPROVE) {
			this.notices.publish(TicketChanged.Kind.REVIEW_APPROVED, ticket);
		}
		return (this.support.approvedToApply(ticket) && this.support.authorMayStillRaise(ticket))
				? this.applier.applyNow(ticket, ApprovalPath.REVIEWED)
				: new Progress(Outcome.DONE, this.support.detail(ticket));
	}

	/**
	 * The author takes a rejection to the HOD, who becomes the reviewer and decides: the ticket goes back under review, one
	 * revision later, with only the HOD to answer. The earlier rejection stays in the history.
	 */
	@Transactional
	public Progress escalate(UUID id, UUID hodUserId) {
		Ticket ticket = this.support.load(id);
		TicketFacts facts = this.support.facts(ticket);
		this.support.requireSeen(facts);
		this.authorization.require(AcademicPermissions.TICKETS_EDIT_OWN, facts);
		if (ticket.status() != TicketStatus.REJECTED) {
			throw ApiException.conflict(NOT_REJECTED, "Only a rejected ticket can be taken to the HOD.");
		}
		this.support.requireAuthorMayStillRaise(ticket);
		List<NewReview> hod = this.support.validatedReviewers(ticket,
				List.of(new ReviewerRequest(hodUserId, ReviewerCapacity.HOD)), false, "hodUserId");
		// A rejected ticket does not expire, so a late escalation is only refused.
		if (this.applier.due(ticket)) {
			throw ApiException.conflict(TicketService.LECTURE_STARTED,
					"The lecture has started, so the ticket can no longer be sent again.");
		}
		requireLectureChangeable(ticket);
		TicketReview rejection = this.support.currentReviews(ticket)
			.stream()
			.filter((review) -> review.status() == ReviewStatus.REJECTED)
			.findFirst()
			.orElseThrow();
		Ticket escalated = this.tickets.update(ticket.escalated());
		this.tickets.insertReviews(id, escalated.revisionNo(),
				List.of(new NewReview(hod.get(0).reviewerUserId(), ReviewerCapacity.HOD, true, rejection.id())));
		this.notices.publish(TicketChanged.Kind.REVIEW_REQUESTED, escalated);
		this.auditLog.record(AuditEntry.of("rescheduling.ticket.escalated", "ticket", id)
			.withChange("from", ticket.status().name())
			.withChange("to", escalated.status().name()));
		return new Progress(Outcome.DONE, this.support.detail(escalated));
	}

	/**
	 * A ticket cannot go back under review for a lecture that is gone, cancelled or has started. A restore is the exception to
	 * the second: it is how a cancelled lecture comes back.
	 */
	private void requireLectureChangeable(Ticket ticket) {
		for (TicketChange change : this.tickets.changesOf(ticket.id())) {
			if (change.sourceOccurrenceId() == null) {
				continue; // An extra lecture does not exist yet, so there is no lecture that could have gone or started.
			}
			LectureView lecture = this.calendar.lecture(change.sourceOccurrenceId())
				.orElseThrow(() -> ApiException.conflict(TicketService.LECTURE_NOT_FOUND,
						"A lecture this ticket concerns no longer exists."));
			if (change.operation() == ChangeOperation.RESTORE) {
				this.support.requireNotStarted(lecture);
			}
			else {
				this.support.requireChangeable(lecture);
			}
		}
	}

	private static ApiException invalid(String field, String code, String message) {
		return ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.",
				List.of(new ApiFieldError(field, code, message)));
	}

}
