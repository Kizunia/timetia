package com.kibootia.backend.issues.web;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * A ticket linked to an issue. {@code visible} says whether the caller may open it, decided with the rules for reading a
 * ticket, so the screen links only to tickets that will open and shows the others as text.
 */
public record LinkedTicket(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean visible) {

}
