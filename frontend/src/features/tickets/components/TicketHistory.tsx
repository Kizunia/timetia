"use client";

import { ErrorAlert } from "@/components/ErrorAlert";
import { useTicketHistory } from "@/features/tickets/api";
import { actorText, historySentence } from "@/features/tickets/lib/history";
import { ApiError } from "@/lib/api/problem";

/**
 * What happened to the ticket, oldest first: when, who, and what, in a sentence. Folded away under "History". It is left
 * out for someone the API does not let read it (403 or 404), and while it loads.
 */
export function TicketHistory({ ticketId }: { ticketId: string }) {
  const query = useTicketHistory(ticketId);

  if (query.isError) {
    if (query.error instanceof ApiError && (query.error.status === 403 || query.error.status === 404)) return null;
    return <ErrorAlert error={query.error} title="The history could not be loaded" />;
  }
  if (!Array.isArray(query.data)) return null;
  const entries = query.data;

  return (
    <details className="rounded-md border p-3">
      <summary className="cursor-pointer text-sm font-medium text-primary">History</summary>
      {entries.length === 0 ? (
        <p className="mt-2 text-sm text-muted-foreground">Nothing is recorded. Entries are kept for a year.</p>
      ) : (
        <ol aria-label="What happened to the ticket" className="mt-2 grid gap-2">
          {entries.map((entry) => (
            <li key={entry.id} className="grid gap-x-3 text-sm sm:grid-cols-[12rem_10rem_1fr]">
              <time dateTime={entry.occurredAt} className="text-muted-foreground">
                {new Date(entry.occurredAt).toLocaleString()}
              </time>
              <span className={entry.actor === "USER" ? "font-medium" : "text-muted-foreground"}>{actorText(entry)}</span>
              <span>{historySentence(entry)}</span>
            </li>
          ))}
        </ol>
      )}
    </details>
  );
}
