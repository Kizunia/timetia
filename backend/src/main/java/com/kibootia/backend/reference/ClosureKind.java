package com.kibootia.backend.reference;

/** Why the campus holds no lectures on some days (data model {@code day_type}, without the working day and the Sunday). */
public enum ClosureKind {

	/** A public or college holiday. */
	HOLIDAY,

	/** An examination period: the timetable's lectures do not run. */
	EXAM_WEEK

}
