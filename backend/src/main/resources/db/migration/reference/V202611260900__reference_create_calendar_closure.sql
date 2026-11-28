-- Days the whole campus is closed to lectures: a holiday or an exam week, from start_date to end_date, both included.
-- A closure is campus-wide (no department or division). Publishing a timetable skips its dates, and a ticket that moves or
-- adds a lecture onto one of them is conflicted (OUTSIDE_CALENDAR). Lectures already on those dates are left as they are.
CREATE TABLE calendar_closure (
    id            BINARY(16)   NOT NULL,
    tenant_id     BINARY(16)   NOT NULL,
    version       BIGINT       NOT NULL,
    created_at    DATETIME(6)  NOT NULL,
    created_by    BINARY(16)   NOT NULL,
    updated_at    DATETIME(6)  NOT NULL,
    updated_by    BINARY(16)   NOT NULL,
    deleted_at    DATETIME(6)  NULL,
    active_marker TINYINT GENERATED ALWAYS AS (IF(deleted_at IS NULL, 1, NULL)) STORED,
    kind          VARCHAR(20)  NOT NULL,
    name          VARCHAR(120) NOT NULL,
    start_date    DATE         NOT NULL,
    end_date      DATE         NOT NULL,
    PRIMARY KEY (id),
    KEY ix_calendar_closure_dates (tenant_id, start_date, end_date),
    CONSTRAINT ck_calendar_closure_kind CHECK (kind IN ('HOLIDAY', 'EXAM_WEEK')),
    CONSTRAINT ck_calendar_closure_dates CHECK (end_date >= start_date)
);
