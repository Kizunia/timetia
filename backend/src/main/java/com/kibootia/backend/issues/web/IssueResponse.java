package com.kibootia.backend.issues.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.kibootia.backend.academic.SessionType;
import com.kibootia.backend.issues.domain.IssueStatus;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/**
 * An issue as the API returns it. {@code batchId} is null for a theory issue, which is for the whole division.
 * {@code mentionedFacultyIds} are faculty records; {@code linkedTicketIds} are the tickets that answer it. The names and
 * codes save the screens a lookup; one is null when its record was deleted. {@code linkedTickets} holds the same tickets
 * as {@code linkedTicketIds}, each with whether the caller may open it.
 */
public record IssueResponse(
		@Schema(requiredMode = REQUIRED) UUID id,
		@Schema(requiredMode = REQUIRED) IssueStatus status,
		@Schema(requiredMode = REQUIRED) SessionType sessionType,
		@Schema(requiredMode = REQUIRED) UUID departmentId,
		@Schema(requiredMode = REQUIRED) UUID divisionId,
		@Schema(nullable = true) UUID batchId,
		@Schema(requiredMode = REQUIRED) String title,
		@Schema(nullable = true) String description,
		@Schema(requiredMode = REQUIRED) UUID openerUserId,
		@Schema(requiredMode = REQUIRED) List<UUID> mentionedFacultyIds,
		@Schema(requiredMode = REQUIRED) List<UUID> linkedTicketIds,
		@Schema(nullable = true) Instant closedAt,
		@Schema(nullable = true) UUID closedByUserId,
		@Schema(requiredMode = REQUIRED) long version,
		@Schema(requiredMode = REQUIRED) Instant createdAt,
		@Schema(requiredMode = REQUIRED) Instant updatedAt,
		@Schema(nullable = true) String openerName,
		@Schema(nullable = true) String closedByName,
		@Schema(nullable = true) String divisionCode,
		@Schema(nullable = true) String batchCode,
		@Schema(requiredMode = REQUIRED) List<MentionedFaculty> mentionedFaculty,
		@Schema(requiredMode = REQUIRED) List<LinkedTicket> linkedTickets) {

}
