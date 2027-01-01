package net.officefloor.tutorial.governancehttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the {@link Price}.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithPrice {

	public void respond(Price price, ObjectResponse<Price> response) {
		response.send(price);
	}
}
