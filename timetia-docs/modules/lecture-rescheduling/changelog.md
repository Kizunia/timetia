# Changelog

- **Type:** reference
- **Module:** lecture-rescheduling
- **Status:** draft
- **Owner:** ishanKulkarni13
- **Last updated:** 2026-11-26

History of business-logic decisions, in the order they were taken with the owner. Each line links to the file that now holds the rule.

## 2026-10-27

**Approval, roles and conflicts**
- Consent for exchange and substitute is optional; the affected faculty can revert ([approval model](rules/approval-model.md), [reverts](rules/reverts.md)).
- No warning level; every conflict blocks; no overrides ([conflict rules](rules/conflict-rules.md)).
- No forced review; no escalation; tickets expire when the lecture starts; CR/BR can reject, escalation to HOD ([approval model](rules/approval-model.md)).
- CR for theory, BR for labs and tutorials; multiple CRs; no assign powers ([permissions](rules/permissions.md)).

**Reverts, same-slot tickets, cancellation, requests**
- Revert until the lecture starts, conflict-checked ([reverts](rules/reverts.md)).
- First approved ticket wins ([same-slot tickets](rules/same-slot-tickets.md)).
- Faculty cancels directly with a reason ([cancellation](rules/cancellation.md)).
- GitHub-style issues from CR and BR ([issues](rules/issues-from-cr-and-br.md)).

**Rooms, notifications, timetable versions**
- Author picks the room; lecture mode; meeting link optional ([rooms](rules/rooms-and-location.md)).
- In-app notifications only, no reminders ([notifications](notifications/triggers.md)).
- Keep and re-check changes on a new ERP version ([integration](integration/timetable-version-changes.md)).

**Shared courses, load, permanent changes, leave**
- Shared-course check skipped ([shared courses](rules/shared-courses.md)); extra lectures count toward load ([faculty load](rules/faculty-load.md)).
- Permanent changes applied by the module for now ([permanent changes](rules/permanent-changes.md)); HOD covers faculty on leave ([faculty on leave](rules/faculty-on-leave.md)).

## 2026-11-06 Ticket lifecycle

- Seven states: Draft, In review, Applied, Rejected, Withdrawn, Expired, Reverted. Open and Approved dropped.
- Conflicted tickets can be reviewed but not applied; a conflict during review sets a "conflicted" flag.
- Applied and Rejected are final; revert and re-submission are new tickets.
- Edits to date, slot, room, lecture or type clear approvals.
- A cancel can be reverted, and an extra lecture can also be raised.
- Tickets expire at the earliest involved occurrence, with no notification.
- Append-only audit log; notification table per transition.

## 2026-11-06 Open questions answered

- The ERP will not help: no API, data seeded manually, no sync for now.
- Meeting link stays optional; multiple CRs kept; in-app only with no reminders; students see results only.
- Question 8 decided: standalone for version 1. The real timetable is arranged manually; webhooks or similar come later and ERP sync is ignored for now.

## 2026-11-06 Spec migration

- The original spec was split into `overview/`, `requirements/`, `flows/`, `data/`, `decisions/` and `integration/erp-ownership.md`, and archived at `_archive/original-spec.md`.
- Shared terms, roles, change types and the room entity moved to `shared/`.
- Spec open question Q4 (room "--") is decided: online.
- Shared courses are handled per batch from a manually seeded list. The conflict check and notifications cover every listed batch. This replaces the earlier "skipped in version 1" decision.

## 2026-11-08 Revert right

- An exchange or substitute can be reverted before the lecture starts by its author, the affected faculty or the HOD, not only the affected faculty.

## 2026-11-09 Rejection and data model audit

- A rejected ticket is edited and resubmitted on the same ticket, with a revision number; Rejected is no longer final ([ADR 0006](decisions/0006-rejected-tickets-edit-and-resubmit.md), [ticket lifecycle](rules/ticket-lifecycle.md)).
- The scraped data model was audited against these docs and standalone version 1 was confirmed ([ADR 0001](decisions/0001-standalone-version-1.md)). Findings and fixes: [audit](../../research/data-model-audit.md), [fixes](../../research/data-model-fixes.md).

## 2026-11-16 Frontend phase 1: the live timetable

- Any signed-in person with a verified email can read campus names (`GET /api/v1/directory/{departments,divisions,batches,rooms,faculties}`), what they teach (`GET /api/v1/directory/me`) and the roles they hold in places (`GET /api/v1/me/scoped-roles`). Before this only a Super Admin could read campus data.
- The web app has a timetable page at `/timetable` (a week in six day columns, division/batch/teacher filters, a side sheet per lecture, `?lecture=<id>` links). A person with a Timetia role is sent there from `/`. Nothing can be changed from it yet.

## 2026-11-16 Frontend phase 2: tickets

- Every kind of ticket can be raised, reviewed, applied and reverted in the web app (`/tickets`, and "Change this lecture" on the timetable). Responses carry names; new endpoints list reviewer candidates and free rooms, and a list filter shows what waits for the caller's review.

## 2026-11-25 Frontend phase 3: issues, notifications, setup

- A notification says who did what, and names the lecture, so a person who may not open tickets (a student) is taken to the lecture instead of a page they cannot see.
- Issues carry names; a teacher can be mentioned and a ticket linked from the issue page. Close and link are offered to the opener and the mentioned teachers only.
- A Super Admin builds the campus and publishes timetables under Administration, and links a faculty member to an account (`PUT /api/v1/faculties/{id}/account`).
- The demo accounts are those of `pnpm seed`; the three extra Keycloak users planned for this phase were not added.
- Shared courses are marked deferred.

## 2026-11-26 Phase 4

- Each ticket shows its history, oldest first: what happened, who did it and when, read from the audit log (`GET /api/v1/tickets/{id}/history`, [audit log](requirements/audit-log.md)).
- A Super Admin keeps holidays and exam weeks (`/api/v1/academic-closures`, Campus setup "Holidays" tab); publishing skips their days, and a ticket that moves or adds a lecture onto one is conflicted as outside the calendar, while lectures already on them are left to be cancelled with tickets ([conflict rules](rules/conflict-rules.md)).
- Room fit is a blocking conflict, by room type only: a change that puts a lecture in a room of the wrong kind is refused as `ROOM_UNFIT` (not for a substitute, a revert or the base timetable; seats stay unchecked) ([rooms](rules/rooms-and-location.md)).
- Reverting the later of two changes makes the earlier one revertible again. A permanent change is reverted for the weeks that can still go back. Another person's draft or rejected revert no longer blocks a revert ([reverts](rules/reverts.md)).
- A new timetable version never discards a live extra lecture, including one whose later change was reverted, or a ticket applied while it was publishing. A cancelled extra lecture no longer blocks publishing. A substitute under review is rechecked when the substitute's time is taken ([reverts](rules/reverts.md)).
- An author may edit, send, escalate or apply a ticket only while they could still raise it; a meeting link must be an http or https address; only a head of the department may be asked as the HOD; reviews can name the version they answer; and ticket review, expiry and permanent-change edge cases were fixed ([ticket lifecycle](rules/ticket-lifecycle.md)). CSV reports no longer let a cell run as a spreadsheet formula.
