package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that there is no such {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class HandleBookNotFound {

	public void handle(@Parameter BookNotFoundException exception,
			@HttpResponse(status = 404) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
// END SNIPPET: tutorial
