package net.officefloor.tutorial.applicationhttpserver.event;

import java.util.List;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the {@link Event} instances.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithEvents {

	public void respond(@Val List<Event> events, ObjectResponse<EventResponse[]> response) {
		response.send(events.stream().map(EventResponse::from).toArray(EventResponse[]::new));
	}
}
