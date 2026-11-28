package com.kibootia.backend.timetable;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MeetingLinksTest {

	@Test
	@DisplayName("an absolute http or https address with a host is a meeting link")
	void webAddresses() {
		for (String link : new String[] { "https://meet.example/abc", "http://meet.example", "HTTPS://Meet.Example/a?b=c#d",
				"https://user@meet.example:8443/room", "https://127.0.0.1/x" }) {
			assertThat(MeetingLinks.isWebLink(link)).as(link).isTrue();
		}
	}

	@Test
	@DisplayName("other schemes, relative addresses, addresses without a host and free text are not")
	void everythingElse() {
		for (String link : new String[] { null, "", "   ", "javascript:alert(1)", "JavaScript://meet.example/%0Aalert(1)",
				"data:text/html,<script>alert(1)</script>", "file:///etc/passwd", "ftp://meet.example/x", "meet.example/abc",
				"//meet.example/abc", "/abc", "http:meet.example", "https://", "https:///abc", "https://meet example",
				" https://meet.example", "ask me in class" }) {
			assertThat(MeetingLinks.isWebLink(link)).as(String.valueOf(link)).isFalse();
		}
	}

}
