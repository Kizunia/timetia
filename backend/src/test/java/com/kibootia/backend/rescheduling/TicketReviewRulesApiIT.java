package com.kibootia.backend.rescheduling;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.kibootia.backend.Await;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Corners of reviewing, editing and raising tickets: who may be asked as the HOD, what a reviewer's answer is checked
 * against, tickets whose time has passed, reverts under review, permanent changes at the edges of the series, and the links
 * of online lectures.
 *
 * <p>Rao teaches OOP theory (Monday 9-10 in R101) and Roy DBMS theory (Monday 10-11 in R101). The term runs from Monday 6
 * July to Friday 31 July 2026.
 */
class TicketReviewRulesApiIT extends ReschedulingApiTest {

	// --- meeting links ----------------------------------------------------------------------------------------------

	@Test
	@DisplayName("a meeting link must be a web address, on a ticket and on a timetable entry")
	void meetingLinksAreWebAddresses() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		post(user(RAO_USER), "/api/v1/tickets", onlineMove(oop, "javascript:alert(1)")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("target.meetingLink")))
			.andExpect(jsonPath("$.errors[*].code", hasItem("invalid_link")));

		String version = draft(this.divisionCseA, "2026-07-13");
		post(admin(), "/api/v1/timetable/versions/" + version + "/entries",
				onlineEntryBody(this.theoryOop, 4, 12, 13).replace("https://meet.example/abc", "meet.example/abc"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("meetingLink")))
			.andExpect(jsonPath("$.errors[*].code", hasItem("invalid_link")));
	}

	@Test
	@DisplayName("changing only the meeting link clears the approvals")
	void changingTheLinkClearsApprovals() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		String ticket = raise(RAO_USER, onlineMove(oop, "https://meet.example/a"));
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY", MEHTA_USER, "OTHER_FACULTY")).andExpect(status().isOk());
		answer(ROY_USER, ticket, "APPROVE").andExpect(status().isOk());

		edit(RAO_USER, ticket, "\"target\":" + onlineTarget("https://meet.example/b")).andExpect(status().isOk())
			.andExpect(jsonPath("$.reviews[?(@.status == 'APPROVED')]").isEmpty());
	}

	// --- who is asked -----------------------------------------------------------------------------------------------

	@Test
	@DisplayName("only a head of the department, or of every department, may be asked or escalated to as the HOD")
	void theHodMustBeOne() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());
		UUID otherHod = personWith("HOD", this.deptMe);
		UUID superHod = personWith("Super HOD", null);

		for (UUID notHere : new UUID[] { ROY_USER, otherHod }) {
			submit(RAO_USER, ticket, reviewers(notHere, "HOD")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[*].code", hasItem("not_an_hod")));
		}
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY")).andExpect(status().isOk());
		post(user(ROY_USER), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"REJECT\",\"reason\":\"No\"}")
			.andExpect(status().isOk());

		escalate(RAO_USER, ticket, otherHod).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("hodUserId")))
			.andExpect(jsonPath("$.errors[*].code", hasItem("not_an_hod")));
		escalate(RAO_USER, ticket, superHod).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IN_REVIEW"));
	}

	@Test
	@DisplayName("a person is asked only once, whatever capacities they are named in")
	void aPersonIsAskedOnce() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());

		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY", ROY_USER, "AFFECTED_FACULTY"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].code", hasItem("duplicate_reviewer")));
	}

	@Test
	@DisplayName("an HOD is offered themselves for the permanent change they raised, so that they can send it")
	void anHodIsOfferedThemselves() throws Exception {
		UUID hod = personWith("HOD", this.deptCse);
		String ticket = raise(hod, "{\"type\":\"PERMANENT_CHANGE\",\"lectureId\":\"" + lecture(this.theoryOop, "2026-07-06")
				+ "\",\"target\":" + target("2026-07-09", 9, 10, this.room101) + "}");

		get(user(hod), "/api/v1/tickets/" + ticket + "/reviewer-candidates").andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.userId == '" + hod + "')].capacity", contains("HOD")));
	}

	@Test
	@DisplayName("a reviewer added to a ticket under review is asked, and those asked before are not asked again")
	void anAddedReviewerIsTold() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY")).andExpect(status().isOk());
		Await.until("Roy to be asked", () -> asked(ROY_USER, ticket) == 1);

		edit(RAO_USER, ticket, "\"target\":" + target("2026-07-09", 9, 10, this.room101) + ",\"reviewers\":"
				+ reviewerList(ROY_USER, "OTHER_FACULTY", MEHTA_USER, "OTHER_FACULTY")).andExpect(status().isOk());

		Await.until("Mehta to be asked", () -> asked(MEHTA_USER, ticket) == 1);
		assertThat(asked(ROY_USER, ticket)).isEqualTo(1);
	}

	// --- answering --------------------------------------------------------------------------------------------------

	@Test
	@DisplayName("an answer to a version that has since been edited is refused as stale")
	void aStaleAnswerIsRefused() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY")).andExpect(status().isOk());
		String seen = version(RAO_USER, ticket);
		// Only the room changes, so nothing on the ticket itself differs; the version rises all the same.
		edit(RAO_USER, ticket, "\"description\":\"Needs to move\",\"target\":" + target("2026-07-09", 9, 10, this.room102))
			.andExpect(status().isOk());

		post(user(ROY_USER), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"APPROVE\",\"version\":" + seen + "}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.stale_ticket"));
		post(user(ROY_USER), "/api/v1/tickets/" + ticket + "/review",
				"{\"decision\":\"APPROVE\",\"version\":" + version(ROY_USER, ticket) + "}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPLIED"));
	}

	@Test
	@DisplayName("two last approvals given at once apply the ticket")
	void simultaneousLastApprovals() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY", MEHTA_USER, "OTHER_FACULTY")).andExpect(status().isOk());

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch together = new CountDownLatch(1);
			List<Future<Integer>> answers = Stream.of(ROY_USER, MEHTA_USER).map((who) -> pool.submit(() -> {
				together.await();
				return answer(who, ticket, "APPROVE").andReturn().getResponse().getStatus();
			})).toList();
			together.countDown();
			for (Future<Integer> answered : answers) {
				assertThat(answered.get(60, TimeUnit.SECONDS)).isEqualTo(200);
			}
		}
		finally {
			pool.shutdownNow();
		}

		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.status").value("APPLIED"));
	}

	// --- time and reverts -------------------------------------------------------------------------------------------

	@Test
	@DisplayName("escalating a rejected ticket after its lecture has started is refused and leaves it rejected")
	void aLateEscalationIsRefused() throws Exception {
		String ticket = raise(RAO_USER, oopToThursday());
		UUID hod = personWith("HOD", this.deptCse);
		submit(RAO_USER, ticket, reviewers(ROY_USER, "OTHER_FACULTY")).andExpect(status().isOk());
		post(user(ROY_USER), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"REJECT\",\"reason\":\"No\"}")
			.andExpect(status().isOk());

		this.clock.set(AFTER_THE_FIRST_LECTURE_STARTS);
		escalate(RAO_USER, ticket, hod).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.lecture_started"));
		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.status").value("REJECTED"));
	}

	@Test
	@DisplayName("a ticket whose time has passed cannot be planned again: it expires")
	void anExpiredTicketCannotBeEdited() throws Exception {
		// The lecture of the 13th moved to the 9th: the ticket lapses on the 9th, before the lecture itself starts.
		String ticket = raise(RAO_USER, move(lecture(this.theoryOop, "2026-07-13"), "2026-07-09", 9, 10, this.room101));

		this.clock.set(Instant.parse("2026-07-09T04:00:00Z"));
		edit(RAO_USER, ticket, "\"target\":" + target("2026-07-16", 9, 10, this.room101)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.ticket_expired"));
		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.status").value("EXPIRED"));
	}

	@Test
	@DisplayName("the revert of a cancellation can be sent for review and taken to the HOD")
	void theRevertOfACancellationCanBeReviewed() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-13");
		String cancelled = raise(RAO_USER, cancel(oop, "Unwell"));
		applyOk(RAO_USER, cancelled);
		UUID hod = personWith("HOD", this.deptCse);
		String revert = read(post(user(RAO_USER), "/api/v1/tickets/" + cancelled + "/revert", null)
			.andExpect(status().isCreated()), "$.id");

		submit(RAO_USER, revert, reviewers(ROY_USER, "OTHER_FACULTY")).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_REVIEW"));
		post(user(ROY_USER), "/api/v1/tickets/" + revert + "/review", "{\"decision\":\"REJECT\",\"reason\":\"No\"}")
			.andExpect(status().isOk());
		escalate(RAO_USER, revert, hod).andExpect(status().isOk());
		answer(hod, revert, "APPROVE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPLIED"));
		get(admin(), "/api/v1/timetable/live/" + oop).andExpect(jsonPath("$.cancelled").value(false));
	}

	// --- permanent changes ------------------------------------------------------------------------------------------

	@Test
	@DisplayName("a permanent change is not raised on a lecture that has been moved to another date")
	void aMovedLectureIsNoAnchor() throws Exception {
		String oop = lecture(this.theoryOop, "2026-07-06");
		applyOk(RAO_USER, raise(RAO_USER, oopToThursday()));

		post(user(RAO_USER), "/api/v1/tickets", permanent(oop, "2026-07-10")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].code", hasItem("moved_lecture")));
	}

	@Test
	@DisplayName("a week that would fall past the end of the term is left out of a permanent change")
	void theLastWeekPastTheTermIsLeftOut() throws Exception {
		// Mondays 6, 13, 20 and 27 to the Saturday after: 11, 18, 25 July, and 1 August, which is after the term.
		post(user(RAO_USER), "/api/v1/tickets", permanent(lecture(this.theoryOop, "2026-07-06"), "2026-07-11"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.changes", hasSize(3)))
			.andExpect(jsonPath("$.changes[2].target.date").value("2026-07-25"))
			.andExpect(jsonPath("$.conflicted").value(false));
	}

	// --- helpers ----------------------------------------------------------------------------------------------------

	private String oopToThursday() {
		return move(lecture(this.theoryOop, "2026-07-06"), "2026-07-09", 9, 10, this.room101);
	}

	private String permanent(String lecture, String date) {
		return "{\"type\":\"PERMANENT_CHANGE\",\"lectureId\":\"" + lecture + "\",\"target\":"
				+ target(date, 9, 10, this.room101) + "}";
	}

	private static String onlineTarget(String link) {
		return "{\"date\":\"2026-07-09\",\"startTime\":\"09:00\",\"endTime\":\"10:00\",\"mode\":\"ONLINE\",\"meetingLink\":\""
				+ link + "\"}";
	}

	private static String onlineMove(String lecture, String link) {
		return "{\"type\":\"RESCHEDULE\",\"lectureId\":\"" + lecture + "\",\"target\":" + onlineTarget(link) + "}";
	}

	/** How many times the person has been told they are asked to review the ticket. */
	private int asked(UUID person, String ticket) {
		return count("select count(*) from notification where notification_type = 'REVIEW_REQUESTED' "
				+ "and recipient_user_id = unhex(?) and ticket_id = unhex(?)", hex(person), hex(UUID.fromString(ticket)));
	}

	private String version(UUID who, String ticket) throws Exception {
		return read(get(user(who), "/api/v1/tickets/" + ticket), "$.version");
	}

	private ResultActions edit(UUID who, String ticket, String fields) throws Exception {
		return put(user(who), "/api/v1/tickets/" + ticket, "{" + fields + ",\"version\":" + version(who, ticket) + "}");
	}

	private ResultActions submit(UUID who, String ticket, String body) throws Exception {
		return post(user(who), "/api/v1/tickets/" + ticket + "/submit", body);
	}

	private ResultActions answer(UUID who, String ticket, String decision) throws Exception {
		return post(user(who), "/api/v1/tickets/" + ticket + "/review", "{\"decision\":\"" + decision + "\"}");
	}

	private ResultActions escalate(UUID who, String ticket, UUID hod) throws Exception {
		return post(user(who), "/api/v1/tickets/" + ticket + "/escalate", "{\"hodUserId\":\"" + hod + "\"}");
	}

	private static String reviewers(Object... userAndCapacity) {
		return "{\"reviewers\":" + reviewerList(userAndCapacity) + "}";
	}

	private static String reviewerList(Object... userAndCapacity) {
		StringBuilder list = new StringBuilder("[");
		for (int i = 0; i < userAndCapacity.length; i += 2) {
			list.append(i == 0 ? "" : ",")
				.append("{\"userId\":\"")
				.append(userAndCapacity[i])
				.append("\",\"capacity\":\"")
				.append(userAndCapacity[i + 1])
				.append("\"}");
		}
		return list.append("]").toString();
	}

}
