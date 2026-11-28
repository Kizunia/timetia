package com.kibootia.backend.reference.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.kibootia.backend.platform.web.PageQuery;
import com.kibootia.backend.platform.web.PageResponse;
import com.kibootia.backend.reference.application.CalendarClosureService;

/**
 * Holidays and exam weeks: the days the campus holds no lectures. Super Admin configuration; the service enforces the
 * permission. A closure cannot be edited; delete it and make another.
 */
@RestController
@RequestMapping("/api/v1/academic-closures")
class AcademicClosuresController {

	private static final Map<String, String> SORTABLE = Map.of("startDate", "startDate", "name", "name", "createdAt",
			"createdAt");

	private static final Sort BY_START = Sort.by(Sort.Direction.ASC, "startDate");

	private final CalendarClosureService closures;

	AcademicClosuresController(CalendarClosureService closures) {
		this.closures = closures;
	}

	@PostMapping
	@ApiResponse(responseCode = "201", description = "The holiday or exam week was created; `Location` is its URL.")
	ResponseEntity<ClosureResponse> create(@Valid @RequestBody CreateClosureRequest request) {
		ClosureResponse created = CatalogMapper.toResponse(
				this.closures.create(request.kind(), request.name(), request.startDate(), request.endDate()));
		return ResponseEntity.created(URI.create("/api/v1/academic-closures/" + created.id())).body(created);
	}

	@GetMapping("/{id}")
	ClosureResponse get(@PathVariable UUID id) {
		return CatalogMapper.toResponse(this.closures.get(id));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@PathVariable UUID id) {
		this.closures.delete(id);
	}

	/**
	 * @param from only closures that end on or after this date
	 * @param to only closures that start on or before this date
	 */
	@GetMapping
	PageResponse<ClosureResponse> list(@ParameterObject @Valid PageQuery query,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
		return PageResponse.of(this.closures.list(from, to, query.toPageable(SORTABLE, BY_START)),
				CatalogMapper::toResponse);
	}

}
