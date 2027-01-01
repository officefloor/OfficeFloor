package net.officefloor.tutorial.statehttpserver;

import java.util.List;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the visits.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithVisits {

	public void respond(RequestNotes notes, ObjectResponse<List<String>> response) {
		response.send(notes.getNotes());
	}
}
// END SNIPPET: tutorial
