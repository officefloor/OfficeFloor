package net.officefloor.tutorial.rolehttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the pay.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithPay {

	public void respond(ObjectResponse<String> response) {
		response.send("Sam is paid $30 an hour");
	}
}
