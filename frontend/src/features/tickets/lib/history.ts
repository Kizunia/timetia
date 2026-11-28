import type { components } from "@/lib/api/schema.gen";
import { CAPACITY_LABEL } from "@/lib/labels";

type Entry = components["schemas"]["TicketHistoryEntryResponse"];

const DECISION_VERB: Record<string, string> = {
  APPROVE: "Approved it",
  REJECT: "Rejected it",
  ACKNOWLEDGE: "Acknowledged it",
};

/** Who acted, in words: their name, "System" for a job, "Deleted user" for an account that is gone. */
export function actorText(entry: Pick<Entry, "actor" | "actorName">): string {
  if (entry.actor === "SYSTEM") return "System";
  if (entry.actor === "ERASED") return "Deleted user";
  return entry.actorName ?? "Unknown user";
}

/** One plain-English sentence for an event of a ticket's history, without the person, who is shown beside it. */
export function historySentence(entry: Entry): string {
  const details = entry.details ?? {};
  switch (entry.event) {
    case "created":
      return details.type === "REVERT" ? "Raised this ticket to revert an applied change." : "Raised the ticket.";
    case "edited": {
      const parts = ["Edited the ticket"];
      if (details.from === "REJECTED") parts.push("it is a draft again");
      if (details.approvalsCleared === "true") parts.push("the approvals given so far were cleared");
      return `${parts.join("; ")}.`;
    }
    case "submitted": {
      const count = Number(details.reviewers);
      if (!Number.isFinite(count) || count < 1) return "Sent it for review.";
      return `Sent it for review to ${count} ${count === 1 ? "person" : "people"}.`;
    }
    case "reviewed": {
      const verb = DECISION_VERB[details.decision ?? ""] ?? "Answered the review";
      const capacity = CAPACITY_LABEL[details.capacity as keyof typeof CAPACITY_LABEL];
      const round = entry.revisionNo && entry.revisionNo > 1 ? ` (round ${entry.revisionNo})` : "";
      const reason = entry.reason ? `: “${entry.reason}”` : "";
      return `${verb}${capacity ? ` as ${capacity}` : ""}${round}${reason}.`;
    }
    case "rejected":
      return "The ticket was rejected.";
    case "escalated":
      return "Took the rejection to the HOD.";
    case "applied":
      return details.path === "SELF"
        ? "The change was applied to the timetable without a review."
        : "The change was applied to the timetable after the review.";
    case "blocked":
      return "Applying was refused: something is in the way.";
    case "conflicted":
      return "Another change now stands in the way of this ticket.";
    case "conflict-cleared":
      return "What stood in the way of this ticket has gone.";
    case "withdrawn":
      return details.afterApproval === "true" ? "Withdrew the ticket after it was approved." : "Withdrew the ticket.";
    case "expired":
      return "The ticket expired: the lecture started before it was applied.";
    case "reverted":
      return "The change was undone by a revert.";
    default: {
      const words = (entry.event ?? "").replace(/-/g, " ").trim();
      return words ? `${words.charAt(0).toUpperCase()}${words.slice(1)}.` : "Something happened.";
    }
  }
}
