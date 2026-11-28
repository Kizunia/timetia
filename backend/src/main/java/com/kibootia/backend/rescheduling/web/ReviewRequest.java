package com.kibootia.backend.rescheduling.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.kibootia.backend.rescheduling.application.TicketReviewService.Decision;

/**
 * The body of {@code POST /api/v1/tickets/{id}/review}: a requested reviewer's answer. {@code APPROVE} agrees,
 * {@code ACKNOWLEDGE} says the change has been seen and never blocks, and {@code REJECT} rejects the ticket and needs a
 * {@code reason}. {@code version}, when given, is the version of the ticket the reviewer read: if the ticket was changed
 * since, the answer is refused as stale.
 */
public record ReviewRequest(@NotNull Decision decision, @Size(max = 500) String reason, Long version) {

}
