package net.officefloor.tutorial.inputhttpserver;

import net.officefloor.web.HttpContentParameter;
import net.officefloor.web.ObjectResponse;

/**
 * Subscribes to the newsletter.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class Subscribe {

	public void subscribe(@HttpContentParameter("email") String email, ObjectResponse<String> response)
			throws InvalidInputException {
		if (email == null) {
			throw new InvalidInputException("email is required");
		}
		response.send("Subscribed " + email);
	}
}
// END SNIPPET: tutorial
