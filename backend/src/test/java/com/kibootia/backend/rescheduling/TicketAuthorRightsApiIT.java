package com.kibootia.backend.rescheduling;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An author acts on their ticket only while they could still raise it: a teacher whose lecture a substitute has taken over,
 * or an HOD who no longer heads the department, cannot edit, send, escalate or apply what they raised before. They still see
 * the ticket and may withdraw it, so the refusal is 403 and not 404.
 *
 * <p>Rao teaches OOP theory (Monday 9-10 in R101) and Roy DBMS theory (Monday 10-11 in R101).
 */
class TicketAuthorRightsApiIT extends ReschedulingApiTest {

	@Test
	@DisplayName("a teacher a substitute has replaced cannot edit, send or apply the reschedule they drafted before")
	void aReplacedTeacherCannotUseAnOldDraft() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String draft = raise(RAO_USER, move(oop, "2026-07-09", 9, 10, this.room101));
		applyOk(RAO_USER, raise(RAO_USER, substitute(oop, this.facultyRoy)));

		edit(RAO_USER, draft, "\"target\":" + target("2026-07-10", 9, 10, this.room101)).andExpect(status().isForbidden());
		post(user(RAO_USER), "/api/v1/tickets/" + draft + "/apply", null).andExpect(status().isForbidden());
		post(user(RAO_USER), "/api/v1/tickets/" + draft + "/submit", reviewers(MEHTA_USER, "OTHER_FACULTY"))
			.andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.date").value("2026-07-06"))
			.andExpect(jsonPath("$.facultyId").value(this.facultyRoy));
		post(user(RAO_USER), "/api/v1/tickets/" + draft + "/withdraw", null).andExpect(status().isOk());

		// The teacher who has the lecture now may move it.
		applyOk(ROY_USER, raise(ROY_USER, move(oop, "2026-07-09", 9, 10, this.room101)));
	}

	@Test
	@DisplayName("a cancellation and a substitute drafted before the lecture changed hands are refused too")
	void aReplacedTeacherCannotCancelOrReassign() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String cancel = raise(RAO_USER, cancel(oop, "Unwell"));
		String substitute = raise(RAO_USER, substitute(oop, this.facultyMehta));
		applyOk(RAO_USER, raise(RAO_USER, substitute(oop, this.facultyRoy)));

		edit(RAO_USER, cancel, "\"reason\":\"Still unwell\"").andExpect(status().isForbidden());
		post(user(RAO_USER), "/api/v1/tickets/" + cancel + "/apply", null).andExpect(status().isForbidden());
		edit(RAO_USER, substitute, "\"substituteFacultyId\":\"" + this.facultyMehta + "\"").andExpect(status().isForbidden());
		post(user(RAO_USER), "/api/v1/tickets/" + substitute + "/apply", null).andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.cancelled").value(false))
			.andExpect(jsonPath("$.facultyId").value(this.facultyRoy));
	}

	@Test
	@DisplayName("an exchange drafted before the author's lecture changed hands is refused")
	void aReplacedTeacherCannotExchange() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String exchange = raise(RAO_USER, "{\"type\":\"EXCHANGE\",\"lectureId\":\"" + oop + "\",\"otherLectureId\":\""
				+ lecture(this.theoryDbms, "2026-07-06") + "\"}");
		applyOk(RAO_USER, raise(RAO_USER, substitute(oop, this.facultyRoy)));

		edit(RAO_USER, exchange, "\"description\":\"Again\"").andExpect(status().isForbidden());
		post(user(RAO_USER), "/api/v1/tickets/" + exchange + "/apply", null).andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.startTime").value("09:00:00"));
	}

	@Test
	@DisplayName("a former HOD cannot send, edit or apply what they raised for a teacher")
	void aFormerHodCannotUseAnOldDraft() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		UUID hod = personWith("HOD", this.deptCse);
		// A role of their own as well, so that they still see their tickets once they no longer head the department.
		assign(hod, "Faculty", null);
		String draft = raise(hod, cancel(oop, "Dr Rao is away"));
		unassign(hod, "HOD", this.deptCse);

		post(user(hod), "/api/v1/tickets/" + draft + "/submit", reviewers(ROY_USER, "OTHER_FACULTY"))
			.andExpect(status().isForbidden());
		edit(hod, draft, "\"reason\":\"Away\"").andExpect(status().isForbidden());
		post(user(hod), "/api/v1/tickets/" + draft + "/apply", null).andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.cancelled").value(false));
	}

	@Test
	@DisplayName("the last approval does not apply a ticket whose author may no longer raise it")
	void theLastApprovalDoesNotMakeUpForALostRole() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		UUID hod = personWith("HOD", this.deptCse);
		assign(hod, "Faculty", null);
		String ticket = raise(hod, cancel(oop, "Dr Rao is away"));
		post(user(hod), "/api/v1/tickets/" + ticket + "/submit", reviewers(ROY_USER, "OTHER_FACULTY"))
			.andExpect(status().isOk());
		unassign(hod, "HOD", this.deptCse);

		post(user(ROY_USER), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"APPROVE\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_REVIEW"))
			.andExpect(jsonPath("$.reviews[0].status").value("APPROVED"));
		post(user(hod), "/api/v1/tickets/" + ticket + "/apply", null).andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.cancelled").value(false));
	}

	@Test
	@DisplayName("a former HOD cannot apply the revert they raised")
	void aFormerHodCannotApplyTheirRevert() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String moved = raise(RAO_USER, move(oop, "2026-07-09", 9, 10, this.room101));
		applyOk(RAO_USER, moved);
		UUID hod = personWith("HOD", this.deptCse);
		assign(hod, "Faculty", null);
		String revert = read(post(user(hod), "/api/v1/tickets/" + moved + "/revert", null).andExpect(status().isCreated()),
				"$.id");
		unassign(hod, "HOD", this.deptCse);

		post(user(hod), "/api/v1/tickets/" + revert + "/apply", null).andExpect(status().isForbidden());
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.date").value("2026-07-09"));
	}

	// --- helpers ----------------------------------------------------------------------------------------------------

	private ResultActions edit(UUID who, String ticket, String fields) throws Exception {
		String version = read(get(user(who), "/api/v1/tickets/" + ticket), "$.version");
		return put(user(who), "/api/v1/tickets/" + ticket, "{" + fields + ",\"version\":" + version + "}");
	}

	private static String substitute(String lecture, String faculty) {
		return "{\"type\":\"SUBSTITUTE\",\"lectureId\":\"" + lecture + "\",\"substituteFacultyId\":\"" + faculty + "\"}";
	}

	private static String reviewers(UUID user, String capacity) {
		return "{\"reviewers\":[{\"userId\":\"" + user + "\",\"capacity\":\"" + capacity + "\"}]}";
	}

}
