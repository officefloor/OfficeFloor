package net.officefloor.tutorial.applicationhttpserver.error;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the request is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleInvalidRequest {

	public void handle(@Parameter InvalidRequestException exception,
			@HttpResponse(status = 400) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
