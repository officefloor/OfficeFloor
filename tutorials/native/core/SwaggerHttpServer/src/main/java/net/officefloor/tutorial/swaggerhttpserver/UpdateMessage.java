package net.officefloor.tutorial.swaggerhttpserver;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import net.officefloor.web.HttpPathParameter;
import net.officefloor.web.ObjectResponse;

/**
 * Updates a message.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class UpdateMessage {

	@Tag(name = "Messages", description = "Messages of the application")
	@Operation(summary = "Update the message", description = "Replaces the message, if there is one")
	public void update(@Parameter(description = "Number of the message", example = "1") @HttpPathParameter("id") String id,
			Request request, ObjectResponse<Response> response) throws MessageNotFoundException {
		if (!"1".equals(id)) {
			throw new MessageNotFoundException();
		}
		response.send(new Response("UPDATED " + request.getId()));
	}
}
// END SNIPPET: tutorial
