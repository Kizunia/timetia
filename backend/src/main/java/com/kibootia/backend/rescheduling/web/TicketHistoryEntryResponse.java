package com.kibootia.backend.rescheduling.web;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.kibootia.backend.rescheduling.application.TicketHistoryEntry.Actor;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/** One thing that happened to a ticket, oldest first in the list: what, who and when. */
public record TicketHistoryEntryResponse(
		@Schema(requiredMode = REQUIRED) UUID id,
		@Schema(requiredMode = REQUIRED) Instant occurredAt,
		@Schema(requiredMode = REQUIRED, description = "What happened: created, edited, submitted, reviewed, rejected, escalated, applied, blocked, conflicted, conflict-cleared, withdrawn, expired or reverted.") String event,
		@Schema(requiredMode = REQUIRED, description = "SYSTEM when no user acted, ERASED when the user is gone.") Actor actor,
		@Schema(nullable = true, description = "Who acted; absent for the system.") UUID actorUserId,
		@Schema(nullable = true, description = "Their current name; absent for the system and for a user who is gone.") String actorName,
		@Schema(nullable = true, description = "The revision a review answered; reviews only.") Integer revisionNo,
		@Schema(nullable = true, description = "The reason the reviewer gave; reviews only.") String reason,
		@Schema(requiredMode = REQUIRED, description = "Details recorded with the event, such as from, to, decision, capacity, type or path.") Map<String, String> details) {

}
