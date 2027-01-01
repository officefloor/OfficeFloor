package net.officefloor.tutorial.rolehttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the opening hours.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithHours {

	public void respond(ObjectResponse<String> response) {
		response.send("9 to 5");
	}
}
