package com.kibootia.backend.rescheduling.application;

import java.util.Collection;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.platform.authorization.Authorization;
import com.kibootia.backend.rescheduling.TicketVisibility;

/**
 * Answers whether tickets are visible to the caller, with the same rules as reading them, for the issues and notifications
 * modules.
 */
@Service
public class TicketVisibilityService implements TicketVisibility {

	private final TicketStore tickets;

	private final TicketSupport support;

	private final Authorization authorization;

	TicketVisibilityService(TicketStore tickets, TicketSupport support, Authorization authorization) {
		this.tickets = tickets;
		this.support = support;
		this.authorization = authorization;
	}

	@Override
	@Transactional(readOnly = true)
	public boolean visibleToCaller(UUID ticketId) {
		return this.tickets.find(ticketId).map((ticket) -> {
			TicketFacts facts = this.support.facts(ticket);
			return this.authorization.can(AcademicPermissions.TICKETS_VIEW, facts)
					|| this.authorization.can(AcademicPermissions.TICKETS_VIEW_IN_SCOPE, facts);
		}).orElse(false);
	}

	/**
	 * One transaction for all of them. Each ticket still takes its own reads (the ticket and its facts), because the store
	 * has no bulk find and the facts are built per ticket; a page holds few linked tickets.
	 */
	@Override
	@Transactional(readOnly = true)
	public Set<UUID> visibleToCaller(Collection<UUID> ticketIds) {
		Set<UUID> visible = new HashSet<>();
		for (UUID ticketId : new HashSet<>(ticketIds)) {
			Optional<Ticket> ticket = (ticketId == null) ? Optional.empty() : this.tickets.find(ticketId);
			if (ticket.isEmpty()) {
				continue;
			}
			TicketFacts facts = this.support.facts(ticket.get());
			if (this.authorization.can(AcademicPermissions.TICKETS_VIEW, facts)
					|| this.authorization.can(AcademicPermissions.TICKETS_VIEW_IN_SCOPE, facts)) {
				visible.add(ticketId);
			}
		}
		return Set.copyOf(visible);
	}

}
