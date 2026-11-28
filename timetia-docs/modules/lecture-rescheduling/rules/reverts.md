# Reverts

- **Type:** rules
- **Module:** lecture-rescheduling
- **Status:** review
- **Owner:** ishanKulkarni13
- **Last updated:** 2026-11-26

An exchange or substitute can be applied without the other faculty's consent ([approval model](approval-model.md)). The right to revert protects that faculty.

- The **author, the affected faculty and the HOD** can each **revert at any time before the lecture starts**. Once it starts, the occurrence is fixed.
- A revert restores the original [occurrence](../../../shared/glossary/occurrence.md).
- The revert is **conflict-checked like any other change**. If the original slot has been taken meanwhile, the revert is **blocked** until the conflict is resolved.
- A revert notifies everyone who was notified of the original change.
- Every revert is written to the audit log.
- A revert is a **new ticket**. The original shows as Reverted, linked to it ([ticket lifecycle](ticket-lifecycle.md)).

## Chains of changes

Only the latest change to a lecture can be reverted. Reverting it hands the lecture back to the change before it, which can then be reverted too.

## Permanent changes

A permanent change covers many weeks, so it is reverted **for what is left of it**. The revert restores each lecture that has not started, whose original slot is still ahead, and that no other ticket has changed since. It leaves the others as they are. It is refused only when no lecture can go back. Once the revert is applied, the whole ticket shows as Reverted.

Every other kind of ticket is reverted whole or not at all.

## Several reverts of one ticket

A new revert is refused while:

- a revert of the ticket is **in review**, whoever raised it; or
- the caller has their **own draft** revert of it; or
- the caller has their **own rejected** revert of it that can still be applied after escalation (its lectures have not changed).

Another person's draft or rejected revert stops nobody, and a revert whose earliest lecture has started stops nobody. If two reverts exist, the first applied wins and the other is blocked.

## Extra lectures

An extra lecture is not reverted; it is cancelled. Reverting a later change to an extra lecture (a move, say) leaves it marked as the extra ticket's. A [new timetable version](../integration/timetable-version-changes.md) is refused while it would replace a **live** extra lecture. A cancelled extra lecture does not block publishing and is replaced along with the rest.
