package com.kibootia.backend.timetable;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * What may be stored as the meeting link of an online lecture. The link is shown to everyone who sees the lecture as
 * something to click, so only an absolute web address is accepted: another scheme (a script, a file, an application) never.
 */
public final class MeetingLinks {

	private MeetingLinks() {
	}

	/** Whether the text is an absolute {@code http} or {@code https} URI that names a host. */
	public static boolean isWebLink(String link) {
		if (link == null) {
			return false;
		}
		try {
			URI uri = new URI(link);
			String scheme = uri.getScheme();
			return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) && uri.getHost() != null;
		}
		catch (URISyntaxException ex) {
			return false;
		}
	}

}
