package net.officefloor.tutorial.corshttpserver;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpResponse;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * Responds to every exception without its own handler.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class HandleException {

	public void handle(@Parameter Exception exception, ServerHttpConnection connection, Logger logger)
			throws IOException {

		HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
		if (exception instanceof HttpException httpException) {
			status = httpException.getHttpStatus(); // such as 404 for no endpoint
		} else {
			logger.log(Level.SEVERE, "Failed to service request", exception);
		}

		HttpResponse response = connection.getResponse();
		response.setStatus(status);
		response.setContentType("application/json", null);
		response.getEntityWriter().write("{\"error\":\"" + status.getStatusMessage() + "\"}");
	}
}
// END SNIPPET: tutorial
