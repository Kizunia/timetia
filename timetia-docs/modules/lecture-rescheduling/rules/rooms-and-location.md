# Rooms and lecture location

- **Type:** rules
- **Module:** lecture-rescheduling
- **Status:** review
- **Owner:** ishanKulkarni13
- **Last updated:** 2026-11-26

Original design: [module spec](../_archive/original-spec.md), sections 8.1 and 12. Where this file differs from the spec, this file wins.

- The **author picks the room**. The free-room list puts the rooms that fit first; the others are shown but cannot be picked.
- **Room fit (built 2026-11-26, by type only).** A ticket that puts an in-person lecture in a room of the wrong kind is refused
  with the `ROOM_UNFIT` conflict:

  | Session | Fits |
  | --- | --- |
  | Lab | a lab room |
  | Theory | a classroom |
  | Tutorial | a tutorial room or a classroom |

  It is checked for every change that chooses a room: a reschedule, each week of a permanent change, an extra lecture and both
  sides of an exchange (two labs that swap keep fitting, since each takes the other's room). It is **not** checked for a
  substitute (the room does not change) or a revert (the lecture goes back where it was), and the **base weekly timetable is
  not held to it**: an administrator may publish a lab in a classroom. A change of such a lecture that keeps that classroom is
  refused, so the author picks a lab room.
- **Seats are not checked.** No class or batch strength is held anywhere, so a room's capacity cannot be compared with
  anything. It is shown in the free-room list only. A projector is not recorded either.
- Every lecture has a [mode](../../../shared/glossary/lecture-mode.md): **in person** or **online**.
- An **in-person** lecture needs a room, so every changed in-person lecture has a place. This applies even when the original lecture had no room.
- An **online** lecture has **no room**, and the room checks are skipped for it. FCTC is an example: it runs fully online.
- Every lecture has one **location** field. For an in-person lecture it holds the **room number**; for an online lecture it holds the **meeting link** (mostly Google Meet).
- The meeting link is **optional for now**. If it is missing, students are told "link to follow". The owner confirmed on 2026-11-06 that it stays optional.
- The ERP's room "--" is read as **online**.
- For in-person lectures the room checks block as described in [conflict rules](conflict-rules.md). A missing projector is plain information only.
