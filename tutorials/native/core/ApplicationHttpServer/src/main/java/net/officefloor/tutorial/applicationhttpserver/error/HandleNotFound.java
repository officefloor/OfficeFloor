package net.officefloor.tutorial.applicationhttpserver.error;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that what is requested does not exist.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleNotFound {

	public void handle(@Parameter NotFoundException exception,
			@HttpResponse(status = 404) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
