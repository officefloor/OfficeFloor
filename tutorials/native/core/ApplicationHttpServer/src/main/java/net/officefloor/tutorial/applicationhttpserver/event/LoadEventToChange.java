package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.plugin.variable.Out;
import net.officefloor.tutorial.applicationhttpserver.error.NotFoundException;
import net.officefloor.web.HttpPathParameter;

/**
 * Loads the {@link Event} of the path, to be changed.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class LoadEventToChange {

	public void load(@HttpPathParameter("eventId") String id, EventRepository repository, Out<Event> loaded)
			throws NotFoundException {
		Event event = id.matches("\\d{1,18}") ? repository.findToChange(Long.parseLong(id)) : null;
		if (event == null) {
			throw new NotFoundException("No event " + id);
		}
		loaded.set(event);
	}
}
// END SNIPPET: tutorial
