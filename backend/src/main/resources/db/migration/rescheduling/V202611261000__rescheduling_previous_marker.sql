-- A lecture carries the ticket whose change is laid over it. Applying another ticket replaces that, so the earlier one is
-- kept on the change, and a revert puts it back: reverting the later of two changes leaves the earlier one revertible.
-- Null when the lecture carried no change, and for changes applied before this column existed.

ALTER TABLE ticket_change_item
    ADD COLUMN before_changed_by_ticket_id BINARY(16) NULL;
