package com.kibootia.backend.timetable.domain;

import com.kibootia.backend.academic.SessionType;

/**
 * Whether a room suits a lecture, by the room's kind alone: a lab needs a lab, a theory lecture a classroom, and a tutorial a
 * tutorial room or a classroom. Seats are not compared, because the strength of a division or batch is not held.
 *
 * <p>The kind of a room is the name of its room type ({@code CLASSROOM}, {@code TUTORIAL_ROOM} or {@code LAB}), as text,
 * because the reference module does not publish the type itself. A kind this class does not know suits nothing.
 */
public final class RoomFit {

	public static final String CLASSROOM = "CLASSROOM";

	public static final String TUTORIAL_ROOM = "TUTORIAL_ROOM";

	public static final String LAB = "LAB";

	private RoomFit() {
	}

	/** @param sessionType the kind of lecture; null when there is none to suit, and then every room fits */
	public static boolean fits(String roomType, SessionType sessionType) {
		if (sessionType == null) {
			return true;
		}
		return switch (sessionType) {
			case LAB -> LAB.equals(roomType);
			case THEORY -> CLASSROOM.equals(roomType);
			case TUTORIAL -> TUTORIAL_ROOM.equals(roomType) || CLASSROOM.equals(roomType);
		};
	}

	/** Why the room does not suit the lecture, e.g. "R101 is a classroom; a lab needs a lab room." */
	public static String whyNot(String roomCode, String roomType, SessionType sessionType) {
		return roomCode + " is " + kindOf(roomType) + "; " + needs(sessionType) + ".";
	}

	private static String kindOf(String roomType) {
		if (roomType == null) {
			return "a room of no recorded kind";
		}
		return switch (roomType) {
			case CLASSROOM -> "a classroom";
			case TUTORIAL_ROOM -> "a tutorial room";
			case LAB -> "a lab room";
			default -> "a room of kind " + roomType;
		};
	}

	private static String needs(SessionType sessionType) {
		return switch (sessionType) {
			case LAB -> "a lab needs a lab room";
			case THEORY -> "a theory lecture needs a classroom";
			case TUTORIAL -> "a tutorial needs a tutorial room or a classroom";
		};
	}

}
