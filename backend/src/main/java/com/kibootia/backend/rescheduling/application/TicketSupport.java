package com.kibootia.backend.rescheduling.application;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.academic.AcademicScopes;
import com.kibootia.backend.academic.LectureAccessFacts;
import com.kibootia.backend.platform.authorization.Authorization;
import com.kibootia.backend.platform.authorization.Caller;
import com.kibootia.backend.platform.authorization.GrantedScope;
import com.kibootia.backend.platform.authorization.ScopedGrants;
import com.kibootia.backend.platform.directory.UserDirectory;
import com.kibootia.backend.platform.directory.UserSummary;
import com.kibootia.backend.platform.errors.ApiException;
import com.kibootia.backend.platform.errors.ApiFieldError;
import com.kibootia.backend.platform.errors.ProblemCodes;
import com.kibootia.backend.platform.tenancy.TenantContext;
import com.kibootia.backend.reference.AcademicDirectory;
import com.kibootia.backend.reference.AssignmentDetails;
import com.kibootia.backend.reference.FacultyDetails;
import com.kibootia.backend.rescheduling.domain.ChangeOperation;
import com.kibootia.backend.rescheduling.domain.ReviewStatus;
import com.kibootia.backend.rescheduling.domain.ReviewerCapacity;
import com.kibootia.backend.rescheduling.domain.Reviews;
import com.kibootia.backend.rescheduling.domain.TicketType;
import com.kibootia.backend.rescheduling.domain.CheckTrigger;
import com.kibootia.backend.timetable.LectureCalendar;
import com.kibootia.backend.timetable.LectureConflict;
import com.kibootia.backend.timetable.LectureChange;
import com.kibootia.backend.timetable.LectureView;

/**
 * What the use cases of tickets have in common: loading a ticket, the facts the policy reads, "a ticket you may not see does
 * not exist", the rule that a lecture that has started or is cancelled cannot be changed, that an author may act on their
 * ticket only while they could still raise it, and the check of the people asked to review. Package-private: it is a helper of
 * the use cases, not a use case, so it has no rule of its own about who may do what; the permissions are the policy's.
 */
@Component
class TicketSupport {

	private final TicketStore tickets;

	private final AcademicDirectory directory;

	private final Authorization authorization;

	private final UserDirectory users;

	private final Clock clock;

	private final LectureCalendar calendar;

	private final ScopedGrants grants;

	TicketSupport(TicketStore tickets, AcademicDirectory directory, Authorization authorization, UserDirectory users,
			Clock clock, LectureCalendar calendar, ScopedGrants grants) {
		this.grants = grants;
		this.calendar = calendar;
		this.tickets = tickets;
		this.directory = directory;
		this.authorization = authorization;
		this.users = users;
		this.clock = clock;
	}

	Ticket load(UUID id) {
		return this.tickets.find(id).orElseThrow(TicketSupport::ticketNotFound);
	}

	/** Loads the ticket and holds it until the transaction ends. It must be the first thing the transaction reads. */
	Ticket loadForUpdate(UUID id) {
		this.tickets.lock(id);
		return load(id);
	}

	/** The facts the policy reads: the ticket, its lecture as it is now, and the people asked to review it. */
	TicketFacts facts(Ticket ticket) {
		UUID assignmentId = ticket.lecture().assignmentId();
		AssignmentDetails assignment = this.directory.assignments(Set.of(assignmentId)).get(assignmentId);
		// The teacher is whoever taught the lecture when the ticket was raised, which a substitute may have changed. Everyone
		// else whose lecture the ticket changes (an exchange), and whoever it hands a lecture to (a substitute), is affected.
		UUID teacherFacultyId = ticket.lecture().facultyId();
		Set<UUID> facultyIds = new HashSet<>();
		facultyIds.add(teacherFacultyId);
		for (TicketChange change : this.tickets.changesOf(ticket.id())) {
			if (change.facultyId() != null) {
				facultyIds.add(change.facultyId());
			}
			if (change.substituteFacultyId() != null) {
				facultyIds.add(change.substituteFacultyId());
			}
		}
		Map<UUID, FacultyDetails> faculties = this.directory.faculties(facultyIds);
		Set<UUID> others = new HashSet<>();
		faculties.forEach((id, faculty) -> {
			if (!id.equals(teacherFacultyId) && faculty.userId() != null) {
				others.add(faculty.userId());
			}
		});
		return TicketFacts.of(ticket, assignment, this.tickets.reviewerUserIds(ticket.id(), ticket.revisionNo()),
				userOf(faculties.get(teacherFacultyId)), others);
	}

	private static UUID userOf(FacultyDetails faculty) {
		return (faculty == null) ? null : faculty.userId();
	}

	/** A ticket the caller may not see is not found, whatever they ask to do with it. */
	void requireSeen(TicketFacts facts) {
		if (!this.authorization.can(AcademicPermissions.TICKETS_VIEW, facts)
				&& !this.authorization.can(AcademicPermissions.TICKETS_VIEW_IN_SCOPE, facts)) {
			throw ticketNotFound();
		}
	}

	TicketDetail detail(Ticket ticket) {
		return new TicketDetail(ticket, this.tickets.changesOf(ticket.id()), this.tickets.latestCheck(ticket.id()),
				this.tickets.reviewsOf(ticket.id()));
	}

	/** The reviews of the revision the ticket is in now; only these count towards whether it is approved. */
	List<TicketReview> currentReviews(Ticket ticket) {
		return this.tickets.reviewsOf(ticket.id()).stream().filter((review) -> review.revisionNo() == ticket.revisionNo()).toList();
	}

	/** Checks the ticket's conflicts, records the result, and flags the ticket when something is in the way. */
	TicketDetail checked(Ticket ticket, CheckTrigger trigger) {
		List<TicketChange> changes = this.tickets.changesOf(ticket.id());
		List<LectureConflict> conflicts = this.calendar.check(toLectureChanges(changes));
		this.tickets.recordCheck(ticket.id(), trigger, conflicts);
		Ticket flagged = ticket.conflicted(!conflicts.isEmpty(), this.clock.instant());
		Ticket saved = (flagged.conflicted() == ticket.conflicted()) ? ticket : this.tickets.update(flagged);
		return new TicketDetail(saved, changes, conflicts, this.tickets.reviewsOf(ticket.id()));
	}

	List<LectureChange> toLectureChanges(List<TicketChange> changes) {
		return changes.stream().map(this::toLectureChange).toList();
	}

	LectureChange toLectureChange(TicketChange change) {
		return switch (change.operation()) {
			case CANCEL -> LectureChange.cancel(change.sourceOccurrenceId(), change.sourceRevision());
			case MOVE -> LectureChange.move(change.sourceOccurrenceId(), change.sourceRevision(), change.target());
			case REASSIGN_FACULTY -> LectureChange.reassign(change.sourceOccurrenceId(), change.sourceRevision(),
					change.substituteFacultyId());
			case CREATE_EXTRA -> LectureChange.create(change.assignmentId(), change.target());
			case RESTORE -> LectureChange.restore(change.sourceOccurrenceId(), change.sourceRevision(), change.target(),
					change.substituteFacultyId());
		};
	}

	// --- whether the author may still act ---------------------------------------------------------------------------

	/**
	 * Refuses the signed-in author when they could no longer raise this ticket: what they teach or head may have changed
	 * since, for example a substitute now teaches the lecture, or they are no longer the HOD. It is the permission that
	 * raising it needs, asked of what the ticket concerns as that is now. A revert keeps its own rule, asked again of the
	 * ticket it undoes. When the lecture or assignment no longer exists there is nothing to ask about, and nothing can be
	 * done to it either, which the use case reports.
	 */
	void requireAuthorMayStillRaise(Ticket ticket) {
		if (ticket.type() == TicketType.REVERT) {
			this.tickets.find(ticket.revertsTicketId()).ifPresent((original) -> {
				TicketFacts facts = facts(original);
				if (!this.authorization.can(AcademicPermissions.TICKETS_REVERT, facts)) {
					this.authorization.require(AcademicPermissions.TICKETS_REVERT_IN_SCOPE, facts);
				}
			});
			return;
		}
		boolean cancel = ticket.type() == TicketType.CANCEL;
		concerned(ticket).ifPresent((now) -> {
			if (!this.authorization.can(cancel ? AcademicPermissions.TICKETS_CANCEL : AcademicPermissions.TICKETS_CREATE, now)) {
				this.authorization.require(cancel ? AcademicPermissions.TICKETS_CANCEL_ON_BEHALF
						: AcademicPermissions.TICKETS_CREATE_ON_BEHALF, now);
			}
		});
	}

	/** Refuses the signed-in author who no longer teaches what the ticket changes: only its teacher applies it alone. */
	void requireAuthorStillTeaches(Ticket ticket) {
		concerned(ticket).ifPresent((now) -> this.authorization.require(AcademicPermissions.TICKETS_CREATE, now));
	}

	/**
	 * The same question as {@link #requireAuthorMayStillRaise}, about the author when somebody else is signed in: the
	 * reviewer whose answer completes a review. {@link Authorization} answers only about the caller, so this reads where the
	 * author holds the permissions.
	 */
	boolean authorMayStillRaise(Ticket ticket) {
		UUID author = ticket.authorUserId();
		if (ticket.type() == TicketType.REVERT) {
			return this.tickets.find(ticket.revertsTicketId()).map((original) -> {
				TicketFacts facts = facts(original);
				return holdsOver(author, AcademicPermissions.TICKETS_REVERT_IN_SCOPE, facts)
						|| (!facts.permanentChange() && !grantsOf(author, AcademicPermissions.TICKETS_REVERT).isEmpty()
								&& (author.equals(facts.authorUserId()) || facts.affectedFacultyUserIds().contains(author)));
			}).orElse(true);
		}
		boolean cancel = ticket.type() == TicketType.CANCEL;
		String own = cancel ? AcademicPermissions.TICKETS_CANCEL : AcademicPermissions.TICKETS_CREATE;
		String onBehalf = cancel ? AcademicPermissions.TICKETS_CANCEL_ON_BEHALF : AcademicPermissions.TICKETS_CREATE_ON_BEHALF;
		return concerned(ticket)
			.map((now) -> (now.teachingFacultyUserIds().contains(author) && !grantsOf(author, own).isEmpty())
					|| holdsOver(author, onBehalf, now))
			.orElse(true);
	}

	/**
	 * What the author's right is about, as it is now: the lecture the ticket was raised on (the first one, which for an
	 * exchange is the author's), or the teaching assignment of an extra lecture. Empty when it no longer exists.
	 */
	private Optional<LectureAccessFacts> concerned(Ticket ticket) {
		TicketChange first = this.tickets.changesOf(ticket.id()).get(0);
		if (first.sourceOccurrenceId() != null) {
			return this.calendar.lecture(first.sourceOccurrenceId()).map((lecture) -> lecture);
		}
		return Optional.ofNullable(this.directory.assignments(Set.of(first.assignmentId())).get(first.assignmentId()))
			.map((assignment) -> AssignmentFacts.of(ticket.tenantId(), assignment));
	}

	private List<GrantedScope> grantsOf(UUID userId, String permission) {
		return this.grants.grantsOf(Caller.user(userId, TenantContext.require(), true), permission);
	}

	/** Whether one of the places where the user holds the permission covers the lecture. */
	private boolean holdsOver(UUID userId, String permission, LectureAccessFacts lecture) {
		return grantsOf(userId, permission).stream().anyMatch((grant) -> grant.isGlobal() || switch (grant.kind()) {
			case AcademicScopes.DEPARTMENT -> grant.id().equals(lecture.departmentId());
			case AcademicScopes.DIVISION -> grant.id().equals(lecture.divisionId());
			case AcademicScopes.BATCH -> lecture.batchIds().contains(grant.id());
			default -> false;
		});
	}

	/** Whether the user is a head of the department: of that department, or of every department (Super HOD). */
	private boolean isHeadOf(UUID userId, UUID departmentId) {
		return grantsOf(userId, AcademicPermissions.TICKETS_APPROVE_PERMANENT).stream()
			.anyMatch((grant) -> grant.isGlobal()
					|| (AcademicScopes.DEPARTMENT.equals(grant.kind()) && grant.id().equals(departmentId)));
	}

	// --- the state of lectures --------------------------------------------------------------------------------------

	/** A lecture that is cancelled or has started cannot be changed. */
	void requireChangeable(LectureView lecture) {
		if (lecture.cancelled()) {
			throw ApiException.conflict(TicketService.LECTURE_CANCELLED, "The lecture is cancelled.");
		}
		requireNotStarted(lecture);
	}

	/** A lecture that has started cannot be changed, not even to restore it. */
	void requireNotStarted(LectureView lecture) {
		if (!lecture.startsAt().isAfter(this.clock.instant())) {
			throw ApiException.conflict(TicketService.LECTURE_STARTED, "The lecture has started, so it can no longer be changed.");
		}
	}

	// --- reviewers --------------------------------------------------------------------------------------------------

	/**
	 * Whether the ticket may be applied now that it is under review: everyone asked has answered and none rejected it, and a
	 * permanent change also has the approval of an HOD, which nobody else's answer can stand in for.
	 */
	boolean approvedToApply(Ticket ticket) {
		List<TicketReview> reviews = currentReviews(ticket);
		if (Reviews.verdictOf(reviews.stream().map(TicketReview::status).toList()) != Reviews.Verdict.APPROVED) {
			return false;
		}
		return ticket.type() != TicketType.PERMANENT_CHANGE || reviews.stream()
			.anyMatch((review) -> review.capacity() == ReviewerCapacity.HOD && review.status() == ReviewStatus.APPROVED);
	}

	/**
	 * Checks the people the author asks to review and returns them as reviews to add. There must be at least one, each person
	 * once (a person answers once, whatever capacities they have), not the author, and each a person who can sign in. Someone
	 * asked in the capacity of HOD must be a head of the ticket's department. What else a person may do as a reviewer is
	 * decided when they answer, by the role and place they hold, so asking someone who cannot review leaves the ticket
	 * waiting; it is the author's to fix.
	 *
	 * @param authorMayApprove whether the author may be asked in the capacity of HOD: an HOD who raises a permanent change for
	 *        their department approves it themselves
	 * @param field the field of the request that errors are reported on
	 */
	List<NewReview> validatedReviewers(Ticket ticket, List<ReviewerRequest> requested, boolean authorMayApprove, String field) {
		UUID author = ticket.authorUserId();
		List<ApiFieldError> errors = new ArrayList<>();
		if (requested == null || requested.isEmpty()) {
			errors.add(new ApiFieldError(field, "required", "Name at least one person to review the ticket."));
			throw invalid(errors);
		}
		Set<UUID> seen = new HashSet<>();
		Map<UUID, UserSummary> found = this.users.find(requested.stream().map(ReviewerRequest::userId).toList());
		for (ReviewerRequest reviewer : requested) {
			if (reviewer.userId().equals(author) && !(authorMayApprove && reviewer.capacity() == ReviewerCapacity.HOD)) {
				errors.add(new ApiFieldError(field, "reviewer_is_author", "The author cannot review their own ticket."));
			}
			else if (!found.containsKey(reviewer.userId()) || !found.get(reviewer.userId()).active()) {
				errors.add(new ApiFieldError(field, "unknown_reviewer",
						"A person asked to review does not exist or cannot sign in."));
			}
			else if (reviewer.capacity() == ReviewerCapacity.HOD
					&& !isHeadOf(reviewer.userId(), ticket.lecture().departmentId())) {
				errors.add(new ApiFieldError(field, "not_an_hod",
						"A person asked as the HOD is not a head of this department."));
			}
			if (!seen.add(reviewer.userId())) {
				errors.add(new ApiFieldError(field, "duplicate_reviewer", "A person is asked only once."));
			}
		}
		if (!errors.isEmpty()) {
			throw invalid(errors);
		}
		return requested.stream().map((reviewer) -> NewReview.of(reviewer.userId(), reviewer.capacity())).toList();
	}

	private static ApiException invalid(List<ApiFieldError> errors) {
		return ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.", errors);
	}

	static ApiException ticketNotFound() {
		return ApiException.notFound(TicketService.TICKET_NOT_FOUND, "There is no ticket with that ID.");
	}

}
