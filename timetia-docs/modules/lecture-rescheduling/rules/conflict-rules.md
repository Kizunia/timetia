# Conflict rules

- **Type:** rules
- **Module:** lecture-rescheduling
- **Status:** review
- **Owner:** ishanKulkarni13
- **Last updated:** 2026-11-26

How tickets are checked. Original design: [module spec](../_archive/original-spec.md), section 10. Where this file differs from the spec, this file wins.

## Every conflict blocks

There is **no warning level**. A ticket cannot be accepted until every [conflict](../../../shared/glossary/conflict.md) is resolved, the same way a merge cannot complete with unresolved conflicts. The author fixes the plan (another slot, room or date) or withdraws. Conflicts are checked when the ticket is raised and again at approval.

| Check | Example |
| --- | --- |
| Faculty already teaching | The faculty already has a lecture in the target slot. |
| Division busy | The division already has a lecture in the target slot. |
| Batch busy | The batch has a lab or tutorial in the target slot. |
| Room occupied | The target room already has a session (in-person lectures only). |
| Room unfit | Wrong room type for the session: a lab needs a lab room, theory a classroom, a tutorial a tutorial room or a classroom (in-person lectures only; see [rooms](rooms-and-location.md)). Seats are not checked, because class strength is not held. |
| Two tickets for the same slot or room | See [same-slot tickets](same-slot-tickets.md). |
| Outside the calendar | Holiday, exam week, Sunday, or outside 08:00 to 20:00. |

A lab occupies two slots, so every check covers both hours.

Shared courses are deferred: when built, the batch and division checks will cover every batch on the shared-course list ([shared courses](shared-courses.md)).

## No overrides

**Nobody can override a conflict**, including the HOD and Super Admin. The academic calendar is fixed, so an extra lecture cannot be scheduled on a holiday, in an exam week or on a Sunday.

## Holidays and exam weeks

A Super Admin keeps the campus's holidays and exam weeks (`timetable.config.manage`, Campus setup, "Holidays" tab). Each is a kind (holiday or exam week), a name and a first and last day, both included, and holds for the whole campus.

- **Publishing** a timetable creates no lectures on those days.
- **A ticket** that moves, adds or restores a lecture onto one of those days is conflicted as "Outside the calendar", with a message that names the closure (for example "2026-08-15 is a holiday (Independence Day)."). A substitute or a cancel is not checked against the calendar, since the lecture keeps its date.
- **Free rooms** are not offered for those days.
- **Lectures that already fall on those days** when the holiday or exam week is created are left as they are. Cancel them with tickets, so that everyone affected is notified. Deleting a holiday or exam week opens its days again; it does not bring back lectures that publishing skipped.

## Plain information, not conflicts

These are shown on the form and on the ticket. They never block and need no acknowledgement.

- The room has no projector the session needs.
- The faculty is above the daily load cap or has too many lectures in a row ([faculty load](faculty-load.md)).
- The change is at short notice.
