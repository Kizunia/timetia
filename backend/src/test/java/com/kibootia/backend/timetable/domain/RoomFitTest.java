package com.kibootia.backend.timetable.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.kibootia.backend.academic.SessionType;

import static org.assertj.core.api.Assertions.assertThat;

class RoomFitTest {

	@Test
	@DisplayName("a lab needs a lab room")
	void aLabNeedsALab() {
		assertThat(RoomFit.fits(RoomFit.LAB, SessionType.LAB)).isTrue();
		assertThat(RoomFit.fits(RoomFit.CLASSROOM, SessionType.LAB)).isFalse();
		assertThat(RoomFit.fits(RoomFit.TUTORIAL_ROOM, SessionType.LAB)).isFalse();
	}

	@Test
	@DisplayName("a theory lecture needs a classroom")
	void theoryNeedsAClassroom() {
		assertThat(RoomFit.fits(RoomFit.CLASSROOM, SessionType.THEORY)).isTrue();
		assertThat(RoomFit.fits(RoomFit.LAB, SessionType.THEORY)).isFalse();
		assertThat(RoomFit.fits(RoomFit.TUTORIAL_ROOM, SessionType.THEORY)).isFalse();
	}

	@Test
	@DisplayName("a tutorial takes a tutorial room or a classroom, not a lab")
	void aTutorialTakesATutorialRoomOrAClassroom() {
		assertThat(RoomFit.fits(RoomFit.TUTORIAL_ROOM, SessionType.TUTORIAL)).isTrue();
		assertThat(RoomFit.fits(RoomFit.CLASSROOM, SessionType.TUTORIAL)).isTrue();
		assertThat(RoomFit.fits(RoomFit.LAB, SessionType.TUTORIAL)).isFalse();
	}

	@Test
	@DisplayName("with no session to suit, every room fits; a room of an unknown kind suits no session")
	void noSessionAndUnknownKinds() {
		assertThat(RoomFit.fits(RoomFit.LAB, null)).isTrue();
		assertThat(RoomFit.fits(null, null)).isTrue();
		assertThat(RoomFit.fits("AUDITORIUM", SessionType.THEORY)).isFalse();
		assertThat(RoomFit.fits(null, SessionType.TUTORIAL)).isFalse();
	}

	@Test
	@DisplayName("the reason names the room, its kind and what the lecture needs")
	void theReason() {
		assertThat(RoomFit.whyNot("R101", RoomFit.CLASSROOM, SessionType.LAB))
			.isEqualTo("R101 is a classroom; a lab needs a lab room.");
		assertThat(RoomFit.whyNot("LAB1", RoomFit.LAB, SessionType.THEORY))
			.isEqualTo("LAB1 is a lab room; a theory lecture needs a classroom.");
		assertThat(RoomFit.whyNot("LAB1", RoomFit.LAB, SessionType.TUTORIAL))
			.isEqualTo("LAB1 is a lab room; a tutorial needs a tutorial room or a classroom.");
		assertThat(RoomFit.whyNot("T1", RoomFit.TUTORIAL_ROOM, SessionType.THEORY))
			.isEqualTo("T1 is a tutorial room; a theory lecture needs a classroom.");
	}

}
