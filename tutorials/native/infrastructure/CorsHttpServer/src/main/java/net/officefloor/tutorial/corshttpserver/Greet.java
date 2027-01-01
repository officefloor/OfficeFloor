package net.officefloor.tutorial.corshttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with a greeting.
 * 
 * @author Daniel Sagenschneider
 */
public class Greet {

	public void greet(ObjectResponse<String> response) {
		response.send("Hello");
	}
}
