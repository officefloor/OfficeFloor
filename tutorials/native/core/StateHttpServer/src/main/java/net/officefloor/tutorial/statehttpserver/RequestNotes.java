package net.officefloor.tutorial.statehttpserver;

import java.util.ArrayList;
import java.util.List;

/**
 * Notes made in servicing the request.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RequestNotes {

	private final List<String> notes = new ArrayList<>();

	public void add(String note) {
		this.notes.add(note);
	}

	public List<String> getNotes() {
		return this.notes;
	}
}
// END SNIPPET: tutorial
