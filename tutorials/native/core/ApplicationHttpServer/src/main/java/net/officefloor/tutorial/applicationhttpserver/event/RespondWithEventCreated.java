package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the created {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithEventCreated {

	public void respond(@Val Event event, @HttpResponse(status = 201) ObjectResponse<EventResponse> response) {
		response.send(EventResponse.from(event));
	}
}
