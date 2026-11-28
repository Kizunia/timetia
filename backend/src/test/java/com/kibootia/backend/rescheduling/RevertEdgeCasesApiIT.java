package com.kibootia.backend.rescheduling;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.kibootia.backend.platform.tenancy.TenantContext;
import com.kibootia.backend.timetable.LectureCalendar;
import com.kibootia.backend.timetable.LectureChange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The corners of reverting and of publishing over applied changes: chains of changes undone one after another, extra
 * lectures, a permanent change whose first weeks are over, who is stopped by whose unfinished revert, a substitute under
 * review, and a ticket applied while a version is being published.
 *
 * <p>Rao teaches OOP theory on Monday 9-10, Roy DBMS theory on Monday 10-11, both in R101 and CSE-A; Mehta teaches
 * Thermodynamics on Monday 9-10 in R201 in ME-A; Thursday is free.
 */
class RevertEdgeCasesApiIT extends ReschedulingApiTest {

	@Autowired
	LectureCalendar calendar;

	@Autowired
	PlatformTransactionManager transactions;

	// --- one change after another -----------------------------------------------------------------------------------

	@Test
	@DisplayName("once the later of two changes is reverted, the earlier one can be reverted too")
	void revertingBothOfTwoChanges() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String first = raise(RAO_USER, move(oop, "2026-07-09", 9, 10, this.room101));
		applyOk(RAO_USER, first);
		String second = raise(RAO_USER, move(oop, "2026-07-10", 9, 10, this.room101));
		applyOk(RAO_USER, second);

		applyOk(RAO_USER, revertOk(RAO_USER, second));
		// The lecture is where the first change put it, and shows as changed by that one again.
		assertThat(changedBy(oop, first)).isTrue();

		applyOk(RAO_USER, revertOk(RAO_USER, first));
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.date").value("2026-07-06"))
			.andExpect(jsonPath("$.changed").value(false));
		get(user(RAO_USER), "/api/v1/tickets/" + first).andExpect(jsonPath("$.status").value("REVERTED"));
		get(user(RAO_USER), "/api/v1/tickets/" + second).andExpect(jsonPath("$.status").value("REVERTED"));
	}

	// --- extra lectures and publishing ------------------------------------------------------------------------------

	@Test
	@DisplayName("a change to an extra lecture that is reverted leaves it the extra ticket's, so publishing still keeps it")
	void aRevertedChangeToAnExtraDoesNotUnmarkIt() throws Exception {
		String extra = applied(RAO_USER, extra("2026-07-09"));
		String lecture = read(get(user(RAO_USER), "/api/v1/tickets/" + extra), "$.change.lectureId");

		String cancel = applied(RAO_USER, cancel(lecture, "Away"));
		applyOk(RAO_USER, revertOk(RAO_USER, cancel));
		assertThat(changedBy(lecture, extra)).isTrue();

		String moved = applied(RAO_USER, move(lecture, "2026-07-10", 9, 10, this.room101));
		applyOk(RAO_USER, revertOk(RAO_USER, moved));
		assertThat(changedBy(lecture, extra)).isTrue();

		publishFrom("2026-07-08").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("timetable.changes_would_be_lost"));
		get(admin(), "/api/v1/timetable/live/" + lecture).andExpect(status().isOk())
			.andExpect(jsonPath("$.cancelled").value(false));
	}

	@Test
	@DisplayName("a cancelled extra lecture does not stop a new version, which supersedes it")
	void aCancelledExtraDoesNotBlockPublishing() throws Exception {
		String extra = applied(RAO_USER, extra("2026-07-09"));
		String lecture = read(get(user(RAO_USER), "/api/v1/tickets/" + extra), "$.change.lectureId");
		publishFrom("2026-07-08").andExpect(status().isConflict());

		applied(RAO_USER, cancel(lecture, "Not needed"));
		publishFrom("2026-07-07").andExpect(status().isOk());
		get(admin(), "/api/v1/timetable/live/" + lecture).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("a ticket applied while a version is being published is not discarded: publishing waits and is refused")
	void publishingDoesNotDiscardAChangeBeingApplied() throws Exception {
		UUID oop = UUID.fromString(lecture(this.theoryOop, "2026-07-13"));
		long revision = TenantContext.callAs(TenantContext.DEFAULT_TENANT,
				() -> this.calendar.lecture(oop).orElseThrow().revision());
		String next = draft(this.divisionCseA, "2026-07-08");
		entry(next, this.theoryOop, 1, 9, 10, this.room101);

		CountDownLatch applied = new CountDownLatch(1);
		CountDownLatch commit = new CountDownLatch(1);
		CompletableFuture<Void> ticket = CompletableFuture
			.runAsync(() -> TenantContext.runAs(TenantContext.DEFAULT_TENANT,
					() -> new TransactionTemplate(this.transactions).executeWithoutResult((status) -> {
						this.calendar.apply(List.of(LectureChange.cancel(oop, revision)), UUID.randomUUID());
						applied.countDown();
						await(commit);
					})));
		assertThat(applied.await(30, TimeUnit.SECONDS)).isTrue();
		CompletableFuture<Integer> publishing = CompletableFuture.supplyAsync(() -> {
			try {
				return post(admin(), "/api/v1/timetable/versions/" + next + "/publish", null).andReturn()
					.getResponse()
					.getStatus();
			}
			catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		});
		// Give publishing time to reach the locked lecture; it cannot finish while the ticket is not committed.
		assertThatThrownBy(() -> publishing.get(3, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
		commit.countDown();

		ticket.get(30, TimeUnit.SECONDS);
		assertThat(publishing.get(30, TimeUnit.SECONDS)).isEqualTo(409);
		assertThat(count("select count(*) from lecture_occurrence where record_status = 'SUPERSEDED'")).isZero();
	}

	// --- a permanent change -----------------------------------------------------------------------------------------

	@Test
	@DisplayName("a permanent change whose first week is over is reverted for the weeks that can still go back")
	void aPermanentChangeIsRevertedForWhatIsLeft() throws Exception {
		UUID hod = personWith("HOD", this.deptCse);
		String permanent = permanentToThursdays(hod);
		// A later one-off to the third week, which therefore is no longer the permanent change's to undo.
		String third = lecture(this.theoryOop, "2026-07-20");
		String oneOff = applied(RAO_USER, move(third, "2026-07-24", 9, 10, this.room101));

		this.clock.set(Instant.parse("2026-07-10T00:00:00Z"));
		String revert = read(post(user(hod), "/api/v1/tickets/" + permanent + "/revert", null)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.changes", hasSize(2))), "$.id");
		applyOk(hod, revert);

		get(admin(), "/api/v1/timetable/live/" + lecture(this.theoryOop, "2026-07-06"))
			.andExpect(jsonPath("$.date").value("2026-07-09"));
		get(admin(), "/api/v1/timetable/live/" + lecture(this.theoryOop, "2026-07-13"))
			.andExpect(jsonPath("$.date").value("2026-07-13"))
			.andExpect(jsonPath("$.changed").value(false));
		get(admin(), "/api/v1/timetable/live/" + third).andExpect(jsonPath("$.date").value("2026-07-24"));
		assertThat(changedBy(third, oneOff)).isTrue();
		get(admin(), "/api/v1/timetable/live/" + lecture(this.theoryOop, "2026-07-27"))
			.andExpect(jsonPath("$.date").value("2026-07-27"));
		get(user(hod), "/api/v1/tickets/" + permanent).andExpect(jsonPath("$.status").value("REVERTED"));
	}

	@Test
	@DisplayName("a permanent change with nothing left that can go back is refused")
	void aPermanentChangeWithNothingLeft() throws Exception {
		UUID hod = personWith("HOD", this.deptCse);
		String permanent = permanentToThursdays(hod);

		this.clock.set(Instant.parse("2026-07-31T00:00:00Z"));
		post(user(hod), "/api/v1/tickets/" + permanent + "/revert", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.lecture_started"));
	}

	// --- unfinished reverts -----------------------------------------------------------------------------------------

	@Test
	@DisplayName("another person's draft revert stops nobody, one's own does, and only the first applied counts")
	void anAbandonedDraftDoesNotBlockOthers() throws Exception {
		String substitute = applied(RAO_USER, substituteRoy(lecture(this.theoryOop, "2026-07-06")));
		String raos = revertOk(RAO_USER, substitute);
		revertExists(RAO_USER, substitute);

		String roys = revertOk(ROY_USER, substitute);
		applyOk(ROY_USER, roys);

		post(user(RAO_USER), "/api/v1/tickets/" + raos + "/apply", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.blocked_by_conflicts"));
		get(user(RAO_USER), "/api/v1/tickets/" + substitute).andExpect(jsonPath("$.revertedByTicketId").value(roys));
	}

	@Test
	@DisplayName("a revert under review blocks everyone; a rejected one only its author, who can escalate it")
	void reviewedAndRejectedReverts() throws Exception {
		String substitute = applied(RAO_USER, substituteRoy(lecture(this.theoryOop, "2026-07-06")));
		String revert = revertOk(RAO_USER, substitute);
		submit(RAO_USER, revert, ROY_USER);
		revertExists(ROY_USER, substitute);

		post(user(ROY_USER), "/api/v1/tickets/" + revert + "/review", "{\"decision\":\"REJECT\",\"reason\":\"No\"}")
			.andExpect(status().isOk());

		revertExists(RAO_USER, substitute);
		revertOk(ROY_USER, substitute);
	}

	// --- rechecking what is under review ----------------------------------------------------------------------------

	@Test
	@DisplayName("a substitute under review is flagged when the substitute is given a lecture at that time")
	void aSubstituteUnderReviewIsRechecked() throws Exception {
		// Mehta is free when Roy's lecture is held, 10-11 on Monday.
		String dbms = lecture(this.theoryDbms, "2026-07-06");
		String substitute = raise(ROY_USER, "{\"type\":\"SUBSTITUTE\",\"lectureId\":\"" + dbms
				+ "\",\"substituteFacultyId\":\"" + this.facultyMehta + "\"}");
		submit(ROY_USER, substitute, RAO_USER);
		get(user(ROY_USER), "/api/v1/tickets/" + substitute).andExpect(jsonPath("$.conflicted").value(false));

		// Then Mehta moves his own lecture into that hour. The substitute ticket names neither that lecture nor a date.
		applied(MEHTA_USER, move(lecture(this.theoryThermo, "2026-07-06"), "2026-07-06", 10, 11, this.room201));

		get(user(ROY_USER), "/api/v1/tickets/" + substitute).andExpect(jsonPath("$.conflicted").value(true))
			.andExpect(jsonPath("$.status").value("IN_REVIEW"));
	}

	// --- helpers ----------------------------------------------------------------------------------------------------

	private String applied(UUID who, String body) throws Exception {
		String ticket = raise(who, body);
		applyOk(who, ticket);
		return ticket;
	}

	private String extra(String date) {
		return "{\"type\":\"EXTRA\",\"assignmentId\":\"" + this.theoryOop + "\",\"target\":"
				+ target(date, 9, 10, this.room101) + "}";
	}

	private String substituteRoy(String lecture) {
		return "{\"type\":\"SUBSTITUTE\",\"lectureId\":\"" + lecture + "\",\"substituteFacultyId\":\"" + this.facultyRoy
				+ "\"}";
	}

	/** Moves Rao's Monday lectures to Thursdays from the first week, approved by the HOD. */
	private String permanentToThursdays(UUID hod) throws Exception {
		String ticket = raise(RAO_USER, "{\"type\":\"PERMANENT_CHANGE\",\"lectureId\":\""
				+ lecture(this.theoryOop, "2026-07-06") + "\",\"target\":" + target("2026-07-09", 9, 10, this.room101) + "}");
		post(user(RAO_USER), "/api/v1/tickets/" + ticket + "/submit",
				"{\"reviewers\":[{\"userId\":\"" + hod + "\",\"capacity\":\"HOD\"}]}").andExpect(status().isOk());
		post(user(hod), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"APPROVE\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPLIED"));
		return ticket;
	}

	private void submit(UUID author, String ticket, UUID reviewer) throws Exception {
		post(user(author), "/api/v1/tickets/" + ticket + "/submit",
				"{\"reviewers\":[{\"userId\":\"" + reviewer + "\",\"capacity\":\"OTHER_FACULTY\"}]}")
			.andExpect(status().isOk());
	}

	private String revertOk(UUID who, String ticket) throws Exception {
		return read(post(user(who), "/api/v1/tickets/" + ticket + "/revert", null).andExpect(status().isCreated()), "$.id");
	}

	private void revertExists(UUID who, String ticket) throws Exception {
		post(user(who), "/api/v1/tickets/" + ticket + "/revert", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.revert_exists"));
	}

	private boolean changedBy(String lecture, String ticket) {
		return count("select count(*) from lecture_occurrence where id = unhex(?) and changed_by_ticket_id = unhex(?)",
				hex(UUID.fromString(lecture)), hex(UUID.fromString(ticket))) == 1;
	}

	private ResultActions publishFrom(String date) throws Exception {
		String next = draft(this.divisionCseA, date);
		entry(next, this.theoryOop, 1, 9, 10, this.room101);
		return post(admin(), "/api/v1/timetable/versions/" + next + "/publish", null);
	}

	private static void await(CountDownLatch latch) {
		try {
			if (!latch.await(60, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out");
			}
		}
		catch (InterruptedException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
