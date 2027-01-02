package net.officefloor.tutorial.healthhttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds that the application is up.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithUp {

	public void respond(ObjectResponse<Health> response) {
		response.send(new Health("UP"));
	}
}
// END SNIPPET: tutorial
