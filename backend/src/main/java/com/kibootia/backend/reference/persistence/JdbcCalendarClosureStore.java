package com.kibootia.backend.reference.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import com.kibootia.backend.reference.ClosureKind;
import com.kibootia.backend.reference.application.CalendarClosure;
import com.kibootia.backend.reference.application.CalendarClosureStore;

/**
 * Keeps the campus's closed days in MySQL with hand-written SQL over JDBC. A closure is a soft-deleted business table like
 * the rest of the reference data. Two ranges share a day when each starts no later than the other ends.
 */
@Component
class JdbcCalendarClosureStore extends JdbcReferenceSupport implements CalendarClosureStore {

	private static final String TABLE = "calendar_closure";

	private static final String COLUMNS = "id, kind, name, start_date, end_date, version, created_at, updated_at";

	/** The columns a page may be sorted on, by the property name the web layer uses. */
	private static final Map<String, String> SORT_COLUMNS = Map.of("startDate", "start_date", "name", "name", "createdAt",
			"created_at");

	private static final String INSERT = """
			INSERT INTO calendar_closure (id, tenant_id, version, created_at, created_by, updated_at, updated_by, kind, name,
			                              start_date, end_date)
			VALUES (?, ?, 0, ?, ?, ?, ?, ?, ?, ?, ?)
			""";

	private static final String FIND = "SELECT " + COLUMNS + """
			 FROM calendar_closure WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL
			""";

	private static final String OVERLAPPING = "SELECT " + COLUMNS + """
			 FROM calendar_closure
			 WHERE tenant_id = ? AND deleted_at IS NULL AND start_date <= ? AND end_date >= ?
			 ORDER BY start_date, id
			""";

	JdbcCalendarClosureStore(DataSource dataSource) {
		super(dataSource);
	}

	@Override
	public CalendarClosure insert(ClosureKind kind, String name, LocalDate startDate, LocalDate endDate) {
		UUID id = newId();
		Instant now = now();
		execute(INSERT, id, tenantForWrite(), now, actor(), now, actor(), kind.name(), name, startDate, endDate);
		return new CalendarClosure(id, kind, name, startDate, endDate, 0, now, now);
	}

	@Override
	public Optional<CalendarClosure> find(UUID id) {
		return queryOne(FIND, JdbcCalendarClosureStore::toClosure, tenant(), id);
	}

	@Override
	public Page<CalendarClosure> search(LocalDate from, LocalDate to, Pageable pageable) {
		Conditions conditions = new Conditions();
		if (to != null) {
			conditions.and("start_date <= ?", to);
		}
		if (from != null) {
			conditions.and("end_date >= ?", from);
		}
		return pageOfLive(COLUMNS, TABLE, conditions, SORT_COLUMNS, JdbcCalendarClosureStore::toClosure, pageable);
	}

	@Override
	public List<CalendarClosure> overlapping(LocalDate from, LocalDate to) {
		return queryList(OVERLAPPING, JdbcCalendarClosureStore::toClosure, tenant(), to, from);
	}

	@Override
	public void delete(UUID id) {
		softDelete(TABLE, id);
	}

	@Override
	public boolean exists(UUID id) {
		return liveRowExists(TABLE, id);
	}

	private static CalendarClosure toClosure(ResultSet row) throws SQLException {
		return new CalendarClosure(uuid(row, "id"), ClosureKind.valueOf(row.getString("kind")), row.getString("name"),
				row.getObject("start_date", LocalDate.class), row.getObject("end_date", LocalDate.class),
				row.getLong("version"), instant(row, "created_at"), instant(row, "updated_at"));
	}

}
