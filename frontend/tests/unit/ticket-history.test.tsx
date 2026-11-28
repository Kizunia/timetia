// @vitest-environment jsdom
import { screen, waitFor, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { TicketHistory } from "@/features/tickets/components/TicketHistory";
import { TicketDetailScreen } from "@/features/tickets/TicketDetailScreen";

import { HOD, ME, OTHER, ticket } from "./tickets-fixtures";
import { json, meWith, problem, renderScreen, stubApi } from "./ui";

vi.mock("sonner", () => ({ toast: { success: vi.fn(), error: vi.fn() } }));
vi.mock("next/navigation", () => ({ useRouter: () => ({ push: vi.fn() }) }));

const HISTORY = "/api/v1/tickets/t-1/history";

function entry(overrides: Record<string, unknown> = {}) {
  return {
    id: `e-${Math.random()}`,
    occurredAt: "2026-07-01T10:00:00Z",
    event: "created",
    actor: "USER",
    actorUserId: ME,
    actorName: "Dr Rao",
    revisionNo: null,
    reason: null,
    details: { type: "RESCHEDULE" },
    ...overrides,
  };
}

/** Raised, sent to two people, approved by both (the HOD with a reason), applied. */
const raisedSubmittedApproved = [
  entry({ id: "e-1" }),
  entry({ id: "e-2", event: "submitted", details: { from: "DRAFT", to: "IN_REVIEW", reviewers: "2" } }),
  entry({
    id: "e-3",
    event: "reviewed",
    actorUserId: OTHER,
    actorName: "Dr Roy",
    revisionNo: 1,
    details: { decision: "APPROVE", capacity: "OTHER_FACULTY" },
  }),
  entry({
    id: "e-4",
    event: "reviewed",
    actorUserId: HOD,
    actorName: "Dr HOD",
    revisionNo: 1,
    reason: "Fine by the department",
    details: { decision: "APPROVE", capacity: "HOD" },
  }),
  entry({ id: "e-5", event: "applied", actorUserId: HOD, actorName: "Dr HOD", details: { to: "APPLIED", path: "REVIEWED" } }),
];

/** Lets the answer that is already in reach the screen, so a test can check what it left out. */
const settle = () => new Promise((resolve) => setTimeout(resolve, 20));

describe("the history of a ticket", () => {
  it("lists what happened, oldest first, with who did it and a sentence for each event", async () => {
    stubApi(() => json(raisedSubmittedApproved));
    renderScreen(<TicketHistory ticketId="t-1" />);

    const list = await screen.findByRole("list", { name: "What happened to the ticket" });
    const items = within(list).getAllByRole("listitem");
    expect(items).toHaveLength(5);
    expect(items[0]).toHaveTextContent("Dr Rao");
    expect(items[0]).toHaveTextContent("Raised the ticket.");
    expect(items[1]).toHaveTextContent("Sent it for review to 2 people.");
    expect(items[2]).toHaveTextContent("Dr Roy");
    expect(items[2]).toHaveTextContent("Approved it as Other teacher.");
    expect(items[3]).toHaveTextContent("Approved it as HOD: “Fine by the department”.");
    expect(items[4]).toHaveTextContent("The change was applied to the timetable after the review.");
    expect(screen.getByText("History")).toBeInTheDocument();
  });

  it("names the system and a deleted account instead of a person", async () => {
    stubApi(() =>
      json([
        entry({ id: "e-1", actor: "ERASED", actorUserId: OTHER, actorName: null }),
        entry({ id: "e-2", event: "expired", actor: "SYSTEM", actorUserId: null, actorName: null, details: {} }),
      ]),
    );
    renderScreen(<TicketHistory ticketId="t-1" />);

    const items = within(await screen.findByRole("list")).getAllByRole("listitem");
    expect(items[0]).toHaveTextContent("Deleted user");
    expect(items[1]).toHaveTextContent("System");
    expect(items[1]).toHaveTextContent("The ticket expired: the lecture started before it was applied.");
  });

  it("says when nothing is recorded", async () => {
    stubApi(() => json([]));
    renderScreen(<TicketHistory ticketId="t-1" />);

    expect(await screen.findByText(/Nothing is recorded/)).toBeInTheDocument();
  });

  it.each([403, 404])("is left out when the API answers %i", async (status) => {
    const stub = stubApi(() => problem(status, status === 404 ? "rescheduling.ticket_not_found" : "platform.forbidden"));
    renderScreen(<TicketHistory ticketId="t-1" />);

    await waitFor(() => expect(stub.calls.some((call) => call.path === HISTORY)).toBe(true));
    await settle();
    expect(screen.queryByText("History")).not.toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("says why when it fails for another reason", async () => {
    stubApi(() => problem(500, "internal_error"));
    renderScreen(<TicketHistory ticketId="t-1" />);

    expect(await screen.findByText("The history could not be loaded")).toBeInTheDocument();
  });

  it("is shown on the ticket, below the reviews", async () => {
    const stub = stubApi((call) => (call.path === HISTORY ? json(raisedSubmittedApproved) : json(ticket())));
    renderScreen(<TicketDetailScreen id="t-1" />, meWith([]));

    expect(await screen.findByText("History")).toBeInTheDocument();
    expect(screen.getAllByText("Dr HOD")).toHaveLength(2);
    expect(stub.calls.some((call) => call.method === "GET" && call.path === HISTORY)).toBe(true);
  });
});
