package com.kibootia.backend.issues;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.kibootia.backend.rescheduling.ReschedulingApiTest;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The names an issue carries so that a screen never shows an id: the people, the place and the faculty mentioned, and which
 * linked tickets the caller may open.
 */
class IssueNamesApiIT extends ReschedulingApiTest {

	@Test
	@DisplayName("a theory issue carries the opener, the division code and the mentioned faculty, on one issue and in a list")
	void theoryIssueNames() throws Exception {
		UUID cr = personWith("CR", this.divisionCseA);
		String issue = read(post(user(cr), "/api/v1/issues", "{\"sessionType\":\"THEORY\",\"divisionId\":\""
				+ this.divisionCseA + "\",\"title\":\"Extra class\",\"mentionedFacultyIds\":[\"" + this.facultyRao + "\"]}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.openerName", startsWith("Given")))
			.andExpect(jsonPath("$.divisionCode").value("CSE-A"))
			.andExpect(jsonPath("$.batchCode").doesNotExist())
			.andExpect(jsonPath("$.closedByName").doesNotExist())
			.andExpect(jsonPath("$.mentionedFaculty[0].id").value(this.facultyRao))
			.andExpect(jsonPath("$.mentionedFaculty[0].name").value("Dr Rao")), "$.id");

		get(user(cr), "/api/v1/issues").andExpect(status().isOk())
			.andExpect(jsonPath("$.items[*].divisionCode", contains("CSE-A")))
			.andExpect(jsonPath("$.items[0].mentionedFaculty[0].name").value("Dr Rao"));

		post(user(cr), "/api/v1/issues/" + issue + "/close", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.closedByName", startsWith("Given")));
	}

	@Test
	@DisplayName("a lab issue carries the batch code, and a deleted faculty member leaves the name out without failing")
	void labIssueNamesAndADeletedFaculty() throws Exception {
		UUID br = personWith("BR", this.batchA1);
		String issue = read(post(user(br), "/api/v1/issues", "{\"sessionType\":\"LAB\",\"batchId\":\"" + this.batchA1
				+ "\",\"title\":\"Repeat lab 1\",\"mentionedFacultyIds\":[\"" + this.facultyRao + "\"]}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.batchCode").value("CSE-A1")), "$.id");

		delete(admin(), "/api/v1/faculties/" + this.facultyRao).andExpect(status().isNoContent());

		get(user(br), "/api/v1/issues/" + issue).andExpect(status().isOk())
			.andExpect(jsonPath("$.mentionedFaculty[0].id").value(this.facultyRao))
			.andExpect(jsonPath("$.mentionedFaculty[0].name").doesNotExist());
	}

	@Test
	@DisplayName("each linked ticket says whether the caller may open it, decided per ticket, on one issue and in a list")
	void linkedTicketsCarryTheirVisibility() throws Exception {
		UUID cr = personWith("CR", this.divisionCseA);
		String issue = read(post(user(cr), "/api/v1/issues", "{\"sessionType\":\"THEORY\",\"divisionId\":\""
				+ this.divisionCseA + "\",\"title\":\"Move OOP\",\"mentionedFacultyIds\":[\"" + this.facultyRao + "\"]}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.linkedTickets", hasSize(0))), "$.id");
		// Rao links a theory ticket of the division, which the CR may see, and a lab ticket, which a division grant does not
		// cover: the CR holds a ticket permission and still may not open that one.
		String theory = raise(RAO_USER, move(lecture(this.theoryOop, "2026-07-06"), "2026-07-09", 9, 10, this.room101));
		String lab = raise(RAO_USER, cancel(lecture(this.labA1, "2026-07-07"), "Away"));
		String path = "/api/v1/issues/" + issue + "/links";
		post(user(RAO_USER), path, "{\"ticketId\":\"" + theory + "\"}").andExpect(status().isOk());
		post(user(RAO_USER), path, "{\"ticketId\":\"" + lab + "\"}").andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedTickets[*].visible", contains(true, true)));
		get(user(cr), "/api/v1/tickets/" + lab).andExpect(status().isNotFound());
		get(user(cr), "/api/v1/tickets/" + theory).andExpect(status().isOk());

		get(user(cr), "/api/v1/issues/" + issue).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedTicketIds", containsInAnyOrder(theory, lab)))
			.andExpect(jsonPath("$.linkedTickets", hasSize(2)))
			.andExpect(jsonPath("$.linkedTickets[?(@.id == '" + theory + "')].visible", contains(true)))
			.andExpect(jsonPath("$.linkedTickets[?(@.id == '" + lab + "')].visible", contains(false)));
		get(user(cr), "/api/v1/issues").andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].linkedTickets[?(@.id == '" + theory + "')].visible", contains(true)))
			.andExpect(jsonPath("$.items[0].linkedTickets[?(@.id == '" + lab + "')].visible", contains(false)));
		get(user(RAO_USER), "/api/v1/issues/" + issue).andExpect(status().isOk())
			.andExpect(jsonPath("$.linkedTickets[*].visible", contains(true, true)));
	}

}
