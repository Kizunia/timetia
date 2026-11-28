package com.kibootia.backend.reference.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.audit.AuditEntry;
import com.kibootia.backend.audit.AuditLog;
import com.kibootia.backend.platform.authorization.RequiresPermission;
import com.kibootia.backend.platform.errors.ApiException;
import com.kibootia.backend.platform.errors.ApiFieldError;
import com.kibootia.backend.platform.errors.ProblemCodes;
import com.kibootia.backend.reference.ClosureKind;

/**
 * The use cases that keep the campus's closed days: holidays and exam weeks. They are Super Admin configuration
 * ({@link AcademicPermissions#CONFIG_MANAGE}) like the terms, and every change is audited. A closure is not edited; it is
 * deleted and made again.
 *
 * <p>A closure is read when a timetable is published (its days get no lectures) and when a change to a lecture is checked
 * (a lecture cannot be moved or added onto it). Lectures that already fall on its days when it is made are left as they are:
 * they are cancelled with tickets, so the people they concern are told.
 */
@Service
public class CalendarClosureService {

	public static final String CLOSURE_NOT_FOUND = "reference.closure_not_found";

	private final CalendarClosureStore closures;

	private final AuditLog auditLog;

	CalendarClosureService(CalendarClosureStore closures, AuditLog auditLog) {
		this.closures = closures;
		this.auditLog = auditLog;
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public CalendarClosure create(ClosureKind kind, String name, LocalDate startDate, LocalDate endDate) {
		if (endDate.isBefore(startDate)) {
			throw ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.",
					List.of(new ApiFieldError("endDate", "end_before_start", "The last closed day is before the first.")));
		}
		CalendarClosure created = this.closures.insert(kind, name.strip(), startDate, endDate);
		this.auditLog.record(AuditEntry.of("reference.calendar-closure.created", "calendar-closure", created.id())
			.withChange("kind", kind.name())
			.withChange("startDate", startDate.toString())
			.withChange("endDate", endDate.toString()));
		return created;
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public CalendarClosure get(UUID id) {
		return this.closures.find(id)
			.orElseThrow(() -> ApiException.notFound(CLOSURE_NOT_FOUND, "There is no holiday or exam week with that ID."));
	}

	/** The closures that share a day with {@code from} to {@code to}; either bound may be null for no limit on that side. */
	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Page<CalendarClosure> list(LocalDate from, LocalDate to, Pageable pageable) {
		return this.closures.search(from, to, pageable);
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public void delete(UUID id) {
		if (!this.closures.exists(id)) {
			throw ApiException.notFound(CLOSURE_NOT_FOUND, "There is no holiday or exam week with that ID.");
		}
		this.closures.delete(id);
		this.auditLog.record(AuditEntry.of("reference.calendar-closure.deleted", "calendar-closure", id));
	}

}
