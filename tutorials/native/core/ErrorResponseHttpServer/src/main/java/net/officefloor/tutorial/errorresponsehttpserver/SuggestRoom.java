package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Suggests another room.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class SuggestRoom {

	public void suggest(@Parameter RoomTakenException exception, Hotel hotel,
			@HttpResponse(status = 409) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage() + ", but room " + hotel.getFreeRoom() + " is free"));
	}
}
// END SNIPPET: tutorial
