package net.officefloor.tutorial.transactionhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Handles exceptions for every endpoint.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class GlobalExceptionHandler {

	public void incorrectPin(@Parameter IncorrectPinException exception,
			@HttpResponse(status = 403) ObjectResponse<String> response) {
		response.send("Incorrect PIN");
	}

	public void accountNotFound(@Parameter AccountNotFoundException exception,
			@HttpResponse(status = 404) ObjectResponse<String> response) {
		response.send("No such account");
	}
}
// END SNIPPET: tutorial
