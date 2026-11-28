package com.kibootia.backend.reference.web;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.kibootia.backend.reference.ClosureKind;

/**
 * The body of {@code POST /api/v1/academic-closures}: a holiday or an exam week from {@code startDate} to {@code endDate},
 * both included. The end date must not be before the start date; a single holiday has the same date twice.
 */
public record CreateClosureRequest(@NotNull ClosureKind kind, @NotBlank @Size(max = 120) String name,
		@NotNull LocalDate startDate, @NotNull LocalDate endDate) {

}
