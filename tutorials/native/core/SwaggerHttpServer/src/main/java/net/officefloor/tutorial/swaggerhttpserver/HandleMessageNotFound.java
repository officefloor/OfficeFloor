package net.officefloor.tutorial.swaggerhttpserver;

import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;
import net.officefloor.plugin.section.clazz.Parameter;

/**
 * Responds that there is no such message.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class HandleMessageNotFound {

	public void handle(@Parameter MessageNotFoundException exception,
			@HttpResponse(status = 404) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse("No such message"));
	}
}
// END SNIPPET: tutorial
