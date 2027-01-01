package net.officefloor.tutorial.rolehttpserver;

import net.officefloor.web.ObjectResponse;
import net.officefloor.web.security.HttpAccessControl;

/**
 * Responds with the profile of the user.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithProfile {

	public void respond(HttpAccessControl user, ObjectResponse<String> response) {
		response.send(user.getPrincipal().getName() + (user.inRole("manager") ? " (manager)" : ""));
	}
}
// END SNIPPET: tutorial
