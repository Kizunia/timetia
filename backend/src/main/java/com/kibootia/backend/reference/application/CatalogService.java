package com.kibootia.backend.reference.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kibootia.backend.academic.AcademicPermissions;
import com.kibootia.backend.audit.AuditEntry;
import com.kibootia.backend.audit.AuditLog;
import com.kibootia.backend.platform.authorization.RequiresPermission;
import com.kibootia.backend.platform.directory.UserDirectory;
import com.kibootia.backend.platform.errors.ApiException;
import com.kibootia.backend.platform.errors.ApiFieldError;
import com.kibootia.backend.platform.errors.ProblemCodes;

/**
 * The use cases that manage the timetable's reference catalog: subjects, rooms, faculty and academic terms. Like the
 * campus structure these are Super Admin configuration ({@link AcademicPermissions#CONFIG_MANAGE}); every mutation is
 * audited with ids only, a code is unique per kind and set once, and only the name is editable here.
 */
@Service
public class CatalogService {

	public static final String SUBJECT_NOT_FOUND = "reference.subject_not_found";

	public static final String ROOM_NOT_FOUND = "reference.room_not_found";

	public static final String FACULTY_NOT_FOUND = "reference.faculty_not_found";

	public static final String TERM_NOT_FOUND = "reference.term_not_found";

	public static final String DUPLICATE_CODE = "reference.duplicate_code";

	/** The account is already linked to another faculty record; one person signs in as one teacher. */
	public static final String ACCOUNT_ALREADY_LINKED = "reference.account_already_linked";

	private final CatalogStore catalog;

	private final CampusStore campus;

	private final AuditLog auditLog;

	private final UserDirectory users;

	CatalogService(CatalogStore catalog, CampusStore campus, AuditLog auditLog, UserDirectory users) {
		this.catalog = catalog;
		this.campus = campus;
		this.auditLog = auditLog;
		this.users = users;
	}

	// --- subjects ---------------------------------------------------------------------------------------------------

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Subject createSubject(String code, String name) {
		String cleanCode = requireFreeCode(code, this.catalog.subjectCodeInUse(code.strip()));
		Subject created = this.catalog.insertSubject(cleanCode, name.strip());
		audit("reference.subject.created", "subject", created.id(), created.code());
		return created;
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Subject getSubject(UUID id) {
		return this.catalog.findSubject(id).orElseThrow(() -> notFound(SUBJECT_NOT_FOUND, "subject"));
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Page<Subject> listSubjects(String text, Pageable pageable) {
		return this.catalog.searchSubjects(text, pageable);
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Subject renameSubject(UUID id, long expectedVersion, String name) {
		if (!this.catalog.subjectExists(id)) {
			throw notFound(SUBJECT_NOT_FOUND, "subject");
		}
		return this.catalog.renameSubject(id, expectedVersion, name.strip());
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public void deleteSubject(UUID id) {
		if (!this.catalog.subjectExists(id)) {
			throw notFound(SUBJECT_NOT_FOUND, "subject");
		}
		this.catalog.deleteSubject(id);
		this.auditLog.record(AuditEntry.of("reference.subject.deleted", "subject", id));
	}

	// --- rooms ------------------------------------------------------------------------------------------------------

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Room createRoom(String code, String name, RoomType roomType, Integer capacity) {
		String cleanCode = requireFreeCode(code, this.catalog.roomCodeInUse(code.strip()));
		Room created = this.catalog.insertRoom(cleanCode, name.strip(), roomType, capacity);
		audit("reference.room.created", "room", created.id(), created.code());
		return created;
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Room getRoom(UUID id) {
		return this.catalog.findRoom(id).orElseThrow(() -> notFound(ROOM_NOT_FOUND, "room"));
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Page<Room> listRooms(String text, Pageable pageable) {
		return this.catalog.searchRooms(text, pageable);
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Room renameRoom(UUID id, long expectedVersion, String name) {
		if (!this.catalog.roomExists(id)) {
			throw notFound(ROOM_NOT_FOUND, "room");
		}
		return this.catalog.renameRoom(id, expectedVersion, name.strip());
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public void deleteRoom(UUID id) {
		if (!this.catalog.roomExists(id)) {
			throw notFound(ROOM_NOT_FOUND, "room");
		}
		this.catalog.deleteRoom(id);
		this.auditLog.record(AuditEntry.of("reference.room.deleted", "room", id));
	}

	// --- faculty ----------------------------------------------------------------------------------------------------

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Faculty createFaculty(String code, String name, UUID departmentId, UUID userId) {
		requireDepartment(departmentId);
		String cleanCode = requireFreeCode(code, this.catalog.facultyCodeInUse(code.strip()));
		if (userId != null) {
			requireKnownUser(userId);
			requireAccountFree(userId, null);
		}
		Faculty created = this.catalog.insertFaculty(cleanCode, name.strip(), departmentId, userId);
		audit("reference.faculty.created", "faculty", created.id(), created.code());
		return created;
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Faculty getFaculty(UUID id) {
		return this.catalog.findFaculty(id).orElseThrow(() -> notFound(FACULTY_NOT_FOUND, "faculty"));
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Page<Faculty> listFaculty(UUID department, String text, Pageable pageable) {
		return this.catalog.searchFaculty(department, text, pageable);
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Faculty renameFaculty(UUID id, long expectedVersion, String name) {
		if (!this.catalog.facultyExists(id)) {
			throw notFound(FACULTY_NOT_FOUND, "faculty");
		}
		return this.catalog.renameFaculty(id, expectedVersion, name.strip());
	}

	/**
	 * Links a faculty member to the account they sign in as, or removes the link when {@code userId} is null. Lectures name
	 * a teacher by their faculty record, so this is what makes "my lectures" and the teacher's own tickets theirs.
	 */
	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Faculty linkFacultyAccount(UUID id, long expectedVersion, UUID userId) {
		if (!this.catalog.facultyExists(id)) {
			throw notFound(FACULTY_NOT_FOUND, "faculty");
		}
		if (userId != null) {
			requireKnownUser(userId);
			requireAccountFree(userId, id);
		}
		Faculty linked = this.catalog.updateFacultyUser(id, expectedVersion, userId);
		this.auditLog.record(AuditEntry.of("reference.faculty.account-linked", "faculty", id)
			.withChange("user", (userId == null) ? "none" : userId.toString()));
		return linked;
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public void deleteFaculty(UUID id) {
		if (!this.catalog.facultyExists(id)) {
			throw notFound(FACULTY_NOT_FOUND, "faculty");
		}
		this.catalog.deleteFaculty(id);
		this.auditLog.record(AuditEntry.of("reference.faculty.deleted", "faculty", id));
	}

	// --- terms ------------------------------------------------------------------------------------------------------

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public AcademicTerm createTerm(String code, String name, LocalDate startDate, LocalDate endDate) {
		if (endDate.isBefore(startDate)) {
			throw ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.",
					List.of(new ApiFieldError("endDate", "end_before_start", "The term's end date is before its start date.")));
		}
		String cleanCode = requireFreeCode(code, this.catalog.termCodeInUse(code.strip()));
		AcademicTerm created = this.catalog.insertTerm(cleanCode, name.strip(), startDate, endDate);
		audit("reference.term.created", "term", created.id(), created.code());
		return created;
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public AcademicTerm getTerm(UUID id) {
		return this.catalog.findTerm(id).orElseThrow(() -> notFound(TERM_NOT_FOUND, "term"));
	}

	@Transactional(readOnly = true)
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public Page<AcademicTerm> listTerms(String text, Pageable pageable) {
		return this.catalog.searchTerms(text, pageable);
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public AcademicTerm renameTerm(UUID id, long expectedVersion, String name) {
		if (!this.catalog.termExists(id)) {
			throw notFound(TERM_NOT_FOUND, "term");
		}
		return this.catalog.renameTerm(id, expectedVersion, name.strip());
	}

	@Transactional
	@RequiresPermission(AcademicPermissions.CONFIG_MANAGE)
	public void deleteTerm(UUID id) {
		if (!this.catalog.termExists(id)) {
			throw notFound(TERM_NOT_FOUND, "term");
		}
		this.catalog.deleteTerm(id);
		this.auditLog.record(AuditEntry.of("reference.term.deleted", "term", id));
	}

	// --- helpers ----------------------------------------------------------------------------------------------------

	private String requireFreeCode(String code, boolean inUse) {
		if (inUse) {
			throw ApiException.conflict(DUPLICATE_CODE, "Something with this code already exists.");
		}
		return code.strip();
	}

	private void requireKnownUser(UUID userId) {
		if (!this.users.find(Set.of(userId)).containsKey(userId)) {
			throw ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.",
					List.of(new ApiFieldError("userId", "unknown_user", "There is no user with that ID.")));
		}
	}

	/**
	 * Refuses an account that another live faculty record already signs in as, because "my lectures" and the teacher's own
	 * tickets would then belong to two teachers. {@code facultyId} is the record being linked, which may keep its own account.
	 */
	private void requireAccountFree(UUID userId, UUID facultyId) {
		boolean taken = this.catalog.findFacultyIdsOfUser(userId).stream().anyMatch((linked) -> !linked.equals(facultyId));
		if (taken) {
			throw ApiException.conflict(ACCOUNT_ALREADY_LINKED, "This account is already linked to another faculty member.");
		}
	}

	private void requireDepartment(UUID departmentId) {
		if (departmentId == null || !this.campus.departmentExists(departmentId)) {
			throw ApiException.invalid(ProblemCodes.VALIDATION_FAILED, "The request contains invalid fields.",
					List.of(new ApiFieldError("departmentId", "unknown_department", "There is no department with that ID.")));
		}
	}

	private void audit(String action, String type, UUID id, String code) {
		this.auditLog.record(AuditEntry.of(action, type, id).withChange("code", code));
	}

	private static ApiException notFound(String code, String what) {
		return ApiException.notFound(code, "There is no " + what + " with that ID.");
	}

}
