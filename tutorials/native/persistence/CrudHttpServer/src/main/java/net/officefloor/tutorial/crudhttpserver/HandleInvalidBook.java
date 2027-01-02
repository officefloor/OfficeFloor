package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the {@link BookRequest} is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleInvalidBook {

	public void handle(@Parameter InvalidBookException exception,
			@HttpResponse(status = 400) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
