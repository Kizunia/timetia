package com.kibootia.backend.reference;

import java.util.UUID;

/**
 * A room as the modules that build on the reference data see it.
 *
 * @param roomType the name of the room type ({@code CLASSROOM}, {@code TUTORIAL_ROOM} or {@code LAB}), as text, because the
 *        type itself is not published; the timetable reads it to tell whether the room suits a lecture
 */
public record RoomDetails(UUID id, String code, String name, String roomType) {

}
