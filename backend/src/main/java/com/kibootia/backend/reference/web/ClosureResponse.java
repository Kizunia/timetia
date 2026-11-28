package com.kibootia.backend.reference.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import com.kibootia.backend.reference.ClosureKind;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

/** A holiday or an exam week as the API returns it; it covers {@code startDate} to {@code endDate}, both included. */
public record ClosureResponse(
		@Schema(requiredMode = REQUIRED) UUID id,
		@Schema(requiredMode = REQUIRED) ClosureKind kind,
		@Schema(requiredMode = REQUIRED) String name,
		@Schema(requiredMode = REQUIRED) LocalDate startDate,
		@Schema(requiredMode = REQUIRED) LocalDate endDate,
		@Schema(requiredMode = REQUIRED) long version,
		@Schema(requiredMode = REQUIRED) Instant createdAt,
		@Schema(requiredMode = REQUIRED) Instant updatedAt) {

}
