package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Handles a taken room for every endpoint not handling it itself.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleRoomTaken {

	public void handle(@Parameter RoomTakenException exception,
			@HttpResponse(status = 409) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
