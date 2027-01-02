package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Handles no such room for every endpoint.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleRoomNotFound {

	public void handle(@Parameter RoomNotFoundException exception,
			@HttpResponse(status = 404) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
