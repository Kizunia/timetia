package com.kibootia.backend.reference;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.kibootia.backend.rescheduling.ReschedulingApiTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Holidays and exam weeks, through the real stack: a Super Admin keeps them ({@code timetable.config.manage}), publishing a
 * timetable leaves their days empty, and no lecture may be moved or added onto them (conflict rules, "Outside the
 * calendar").
 *
 * <p>The week is as in {@link ReschedulingApiTest}: CSE-A has OOP theory (Rao) on Monday 9-10 in R101, ME-A has
 * Thermodynamics (Mehta) on Monday 9-10 in R201, and Thursdays are free. The term runs from 6 to 31 July 2026.
 */
class CalendarClosureApiIT extends ReschedulingApiTest {

	private static final String PATH = "/api/v1/academic-closures";

	// --- keeping them -----------------------------------------------------------------------------------------------

	@Test
	@DisplayName("a Super Admin creates, reads, lists by dates and deletes a holiday, and each change is audited")
	void createsListsAndDeletesAHoliday() throws Exception {
		String id = read(post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-16", "2026-07-16"))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", containsString(PATH + "/")))
			.andExpect(jsonPath("$.kind").value("HOLIDAY"))
			.andExpect(jsonPath("$.name").value("Founders Day"))
			.andExpect(jsonPath("$.startDate").value("2026-07-16"))
			.andExpect(jsonPath("$.endDate").value("2026-07-16"))
			.andExpect(jsonPath("$.version").value(0)), "$.id");
		post(admin(), PATH, closure("EXAM_WEEK", "Mid-semester exams", "2026-07-20", "2026-07-25"))
			.andExpect(status().isCreated());

		get(admin(), PATH + "/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Founders Day"));
		get(admin(), PATH + "?size=100").andExpect(status().isOk())
			.andExpect(jsonPath("$.items[*].name", contains("Founders Day", "Mid-semester exams")))
			.andExpect(jsonPath("$.page.totalElements").value(2));
		// A range lists the closures it shares a day with, and only those.
		get(admin(), PATH + "?from=2026-07-24&to=2026-07-31").andExpect(status().isOk())
			.andExpect(jsonPath("$.items[*].name", contains("Mid-semester exams")));
		get(admin(), PATH + "?from=2026-08-01").andExpect(status().isOk()).andExpect(jsonPath("$.page.totalElements").value(0));

		delete(admin(), PATH + "/" + id).andExpect(status().isNoContent());
		get(admin(), PATH + "/" + id).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.code").value("reference.closure_not_found"));
		delete(admin(), PATH + "/" + id).andExpect(status().isNotFound());
		get(admin(), PATH + "?size=100").andExpect(jsonPath("$.items[*].name", not(hasItem("Founders Day"))));

		assertThat(count("select count(*) from audit_entry where action = 'reference.calendar-closure.created'")).isEqualTo(2);
		assertThat(count("select count(*) from audit_entry where action = 'reference.calendar-closure.deleted'")).isEqualTo(1);
	}

	@Test
	@DisplayName("the last day may not be before the first, and the kind, name and dates are required")
	void theRequestIsChecked() throws Exception {
		post(admin(), PATH, closure("EXAM_WEEK", "Exams", "2026-07-25", "2026-07-20")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("endDate"))
			.andExpect(jsonPath("$.errors[0].code").value("end_before_start"));
		post(admin(), PATH, closure("WEEKEND", "Exams", "2026-07-20", "2026-07-25")).andExpect(status().isBadRequest());
		post(admin(), PATH, closure("HOLIDAY", " ", "2026-07-20", "2026-07-20")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("name")));
		post(admin(), PATH, "{\"kind\":\"HOLIDAY\",\"name\":\"Day\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[*].field", hasItem("startDate")))
			.andExpect(jsonPath("$.errors[*].field", hasItem("endDate")));
		assertThat(count("select count(*) from calendar_closure")).isZero();
	}

	@Test
	@DisplayName("only a Super Admin keeps them: anyone else is refused, and so is an unverified or unknown caller")
	void onlyASuperAdminKeepsThem() throws Exception {
		String id = read(post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-16", "2026-07-16"))
			.andExpect(status().isCreated()), "$.id");
		UUID somebody = somebody();

		post(user(RAO_USER), PATH, closure("HOLIDAY", "Mine", "2026-07-17", "2026-07-17")).andExpect(status().isForbidden());
		get(user(somebody), PATH).andExpect(status().isForbidden());
		get(user(somebody), PATH + "/" + id).andExpect(status().isForbidden());
		delete(user(RAO_USER), PATH + "/" + id).andExpect(status().isForbidden());
		get(unverified(somebody), PATH).andExpect(status().isForbidden());
		this.mvc.perform(MockMvcRequestBuilders.get(PATH)).andExpect(status().isUnauthorized());

		assertThat(count("select count(*) from calendar_closure where deleted_at is null")).isEqualTo(1);
	}

	// --- what they do to the timetable --------------------------------------------------------------------------------

	@Test
	@DisplayName("publishing leaves a holiday without lectures; the weeks around it keep theirs")
	void publishingSkipsAClosedDay() throws Exception {
		// Monday 27 July is a holiday. A new ME-A version from Monday the 20th makes the Monday lectures again from there.
		post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-27", "2026-07-27")).andExpect(status().isCreated());
		String version = draft(this.divisionMeA, "2026-07-20");
		entry(version, this.theoryThermo, 1, 9, 10, this.room201);

		post(admin(), "/api/v1/timetable/versions/" + version + "/publish", null).andExpect(status().isOk())
			.andExpect(jsonPath("$.occurrencesCreated").value(1))
			.andExpect(jsonPath("$.occurrencesSuperseded").value(2));

		assertThat(activeThermodynamicsOn("2026-07-20")).isEqualTo(1);
		assertThat(activeThermodynamicsOn("2026-07-27")).as("no lecture on the holiday").isZero();
		assertThat(activeThermodynamicsOn("2026-07-13")).as("the lectures of the earlier version stay").isEqualTo(1);
	}

	@Test
	@DisplayName("a lecture already on a day that becomes a holiday is left as it is, to be cancelled with a ticket")
	void lecturesAlreadyOnTheDayAreLeft() throws Exception {
		post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-13", "2026-07-13")).andExpect(status().isCreated());

		assertThat(activeThermodynamicsOn("2026-07-13")).isEqualTo(1);
		String cancel = raise(MEHTA_USER, cancel(lecture(this.theoryThermo, "2026-07-13"), "Founders Day"));
		get(user(MEHTA_USER), "/api/v1/tickets/" + cancel).andExpect(jsonPath("$.conflicted").value(false));
	}

	@Test
	@DisplayName("a lecture cannot be moved onto a holiday: the ticket is conflicted and cannot be applied")
	void aRescheduleOntoAHolidayIsConflicted() throws Exception {
		post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-16", "2026-07-16")).andExpect(status().isCreated());
		String oop = lecture(this.theoryOop, "2026-07-06");

		String ticket = raise(RAO_USER, move(oop, "2026-07-16", 9, 10, this.room101));

		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.conflicted").value(true))
			.andExpect(jsonPath("$.conflicts[*].type", hasItem("OUTSIDE_CALENDAR")))
			.andExpect(jsonPath("$.conflicts[*].message", hasItem("2026-07-16 is a holiday (Founders Day).")));
		post(user(RAO_USER), "/api/v1/tickets/" + ticket + "/apply", null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("rescheduling.blocked_by_conflicts"));
		assertThat(lecture(this.theoryOop, "2026-07-06")).isEqualTo(oop);
	}

	@Test
	@DisplayName("an extra lecture cannot be added in an exam week")
	void anExtraLectureInAnExamWeekIsConflicted() throws Exception {
		post(admin(), PATH, closure("EXAM_WEEK", "Mid-semester exams", "2026-07-20", "2026-07-25"))
			.andExpect(status().isCreated());

		String ticket = raise(RAO_USER, "{\"type\":\"EXTRA\",\"assignmentId\":\"" + this.theoryOop
				+ "\",\"description\":\"Extra class\",\"target\":" + target("2026-07-23", 9, 10, this.room101) + "}");

		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.conflicted").value(true))
			.andExpect(jsonPath("$.conflicts[*].type", hasItem("OUTSIDE_CALENDAR")))
			.andExpect(jsonPath("$.conflicts[*].message", hasItem("2026-07-23 is in an exam week (Mid-semester exams).")));
	}

	@Test
	@DisplayName("once the holiday is deleted the day is open again")
	void aDeletedHolidayNoLongerBlocks() throws Exception {
		String id = read(post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-16", "2026-07-16"))
			.andExpect(status().isCreated()), "$.id");
		delete(admin(), PATH + "/" + id).andExpect(status().isNoContent());

		String ticket = raise(RAO_USER, move(lecture(this.theoryOop, "2026-07-06"), "2026-07-16", 9, 10, this.room101));

		get(user(RAO_USER), "/api/v1/tickets/" + ticket).andExpect(jsonPath("$.conflicted").value(false));
	}

	@Test
	@DisplayName("free rooms are not offered on a closed day")
	void noFreeRoomsOnAClosedDay() throws Exception {
		post(admin(), PATH, closure("HOLIDAY", "Founders Day", "2026-07-16", "2026-07-16")).andExpect(status().isCreated());

		get(user(RAO_USER), "/api/v1/timetable/free-rooms?date=2026-07-16&startTime=09:00&endTime=10:00")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors[0].field").value("date"))
			.andExpect(jsonPath("$.errors[0].code").value("closed_day"));
		get(user(RAO_USER), "/api/v1/timetable/free-rooms?date=2026-07-09&startTime=09:00&endTime=10:00")
			.andExpect(status().isOk());
	}

	// --- helpers ----------------------------------------------------------------------------------------------------

	private static String closure(String kind, String name, String startDate, String endDate) {
		return "{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"startDate\":\"" + startDate + "\",\"endDate\":\""
				+ endDate + "\"}";
	}

	private int activeThermodynamicsOn(String date) {
		return count("select count(*) from lecture_occurrence where record_status = 'ACTIVE' and occurrence_date = ? "
				+ "and assignment_id = unhex(?)", date, hex(UUID.fromString(this.theoryThermo)));
	}

}
