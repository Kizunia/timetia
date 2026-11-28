# Audit log

- **Type:** spec
- **Module:** lecture-rescheduling
- **Status:** draft
- **Owner:** ishanKulkarni13
- **Last updated:** 2026-11-26

Migrated from the original [spec](../_archive/original-spec.md), sections 2, 4, 5 and 9.

Every action is written to an append-only audit log: who, what, when and from which state. See [ticket lifecycle](../rules/ticket-lifecycle.md).

## Ticket history

Each ticket shows its own history, oldest first, under "History" on the ticket page (`GET /api/v1/tickets/{id}/history`). An entry says what happened (raised, edited, sent for review, reviewed, rejected, escalated, applied, blocked, conflicted, conflict cleared, withdrawn, expired, reverted), who did it (their current name; "System" for the expiry job and the conflict re-checks; "Deleted user" for an account that is gone) and when, with the details recorded with it, such as the state it moved from and to, a review's decision and capacity, and how it was applied.

- **Source.** The history is the audit entries whose target is the ticket, read through the audit module's published `AuditTrail` port. Nothing is stored twice. Entries older than the audit retention period (365 days by default) have been purged and no longer appear.
- **Review reasons.** The audit log holds no free text, so a review's reason and revision are taken from the review itself, matched by its reviewer and the time it was decided.
- **Who may read it.** The permissions the role templates already grant decide it, through the policy and the ticket's facts: `rescheduling.ticket-audit.view` (Faculty) for the people on the ticket, `rescheduling.ticket-audit.view-in-scope` (HOD, Super HOD, CR, BR) for the roles whose place covers its lecture, the same rules as seeing the ticket, and `rescheduling.audit.view-all` (Super Admin) for any ticket. Anyone else is answered 404, as for a ticket they cannot see; a caller whose email address is not verified is answered 403.
