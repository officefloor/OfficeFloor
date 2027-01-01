package net.officefloor.tutorial.rolehttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the roster.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithRoster {

	public void respond(ObjectResponse<String> response) {
		response.send("Sam works Monday");
	}
}
// END SNIPPET: tutorial
