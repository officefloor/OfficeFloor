package net.officefloor.tutorial.inputhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the input is not valid.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class HandleInvalidInput {

	public void handle(@Parameter InvalidInputException exception,
			@HttpResponse(status = 400) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
// END SNIPPET: tutorial
