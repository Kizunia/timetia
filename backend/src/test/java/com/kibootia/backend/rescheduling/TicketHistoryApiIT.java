package com.kibootia.backend.rescheduling;

import java.util.List;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The history of a ticket, {@code GET /api/v1/tickets/{id}/history}: its audit entries, oldest first, with who acted and
 * when. The people on the ticket and the roles whose place covers its lecture may read it, the administrator may read any;
 * everyone else is told there is no such ticket.
 *
 * <p>Rao raises a move of his OOP lecture of the first Monday to Thursday, sends it to Roy and the HOD of CSE, and both
 * approve, which applies it.
 */
class TicketHistoryApiIT extends ReschedulingApiTest {

	private String ticket;

	private UUID hod;

	@BeforeEach
	void raiseSubmitAndApprove() throws Exception {
		this.ticket = raise(RAO_USER, move(lecture(this.theoryOop, "2026-07-06"), "2026-07-09", 9, 10, this.room101));
		this.hod = personWith("HOD", this.deptCse);
		post(user(RAO_USER), path("/submit"), "{\"reviewers\":[{\"userId\":\"" + ROY_USER
				+ "\",\"capacity\":\"OTHER_FACULTY\"},{\"userId\":\"" + this.hod + "\",\"capacity\":\"HOD\"}]}")
			.andExpect(status().isOk());
		post(user(ROY_USER), path("/review"), "{\"decision\":\"APPROVE\"}").andExpect(status().isOk());
		post(user(this.hod), path("/review"), "{\"decision\":\"APPROVE\",\"reason\":\"Fine by the department\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("APPLIED"));
	}

	@Test
	@DisplayName("the author reads what happened, oldest first: raised, sent for review, two approvals, applied")
	void theAuthorReadsTheEventsInOrder() throws Exception {
		String json = get(user(RAO_USER), path("/history")).andExpect(status().isOk())
			.andExpect(jsonPath("$", hasSize(5)))
			.andExpect(jsonPath("$[0].event").value("created"))
			.andExpect(jsonPath("$[0].actor").value("USER"))
			.andExpect(jsonPath("$[0].actorUserId").value(RAO_USER.toString()))
			.andExpect(jsonPath("$[0].actorName").value(not(emptyOrNullString())))
			.andExpect(jsonPath("$[0].occurredAt").isNotEmpty())
			.andExpect(jsonPath("$[0].details.type").value("RESCHEDULE"))
			.andExpect(jsonPath("$[1].details.reviewers").value("2"))
			.andExpect(jsonPath("$[2].actorUserId").value(ROY_USER.toString()))
			.andExpect(jsonPath("$[2].details.decision").value("APPROVE"))
			.andExpect(jsonPath("$[2].revisionNo").value(1))
			.andExpect(jsonPath("$[3].actorUserId").value(this.hod.toString()))
			.andExpect(jsonPath("$[3].details.capacity").value("HOD"))
			.andExpect(jsonPath("$[3].reason").value("Fine by the department"))
			.andExpect(jsonPath("$[4].details.to").value("APPLIED"))
			.andExpect(jsonPath("$[4].details.path").value("REVIEWED"))
			.andReturn()
			.getResponse()
			.getContentAsString();
		List<String> events = JsonPath.read(json, "$[*].event");
		assertThat(events).containsExactly("created", "submitted", "reviewed", "reviewed", "applied");
	}

	@Test
	@DisplayName("a reviewer, an HOD whose department covers the lecture and the administrator may read it too")
	void othersWhoMaySeeItReadIt() throws Exception {
		get(user(ROY_USER), path("/history")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(5)));
		get(user(personWith("HOD", this.deptCse)), path("/history")).andExpect(status().isOk());
		get(admin(), path("/history")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(5)));
	}

	@Test
	@DisplayName("someone who may not see the ticket is told there is no such ticket, and so is anyone asking for one that does not exist")
	void aHiddenTicketIsNotFound() throws Exception {
		get(user(MEHTA_USER), path("/history")).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("rescheduling.ticket_not_found"));
		get(user(personWith("HOD", this.deptMe)), path("/history")).andExpect(status().isNotFound());
		get(user(personWith("CR", this.divisionMeA)), path("/history")).andExpect(status().isNotFound());
		get(user(RAO_USER), "/api/v1/tickets/" + UUID.randomUUID() + "/history").andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("a caller with no token is 401, and one whose email address is not verified is 403")
	void unauthenticatedAndUnverifiedCallersAreRefused() throws Exception {
		this.mvc.perform(MockMvcRequestBuilders.get(path("/history"))).andExpect(status().isUnauthorized());
		get(unverified(RAO_USER), path("/history")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("platform.email_not_verified"));
	}

	private String path(String action) {
		return "/api/v1/tickets/" + this.ticket + action;
	}

}
