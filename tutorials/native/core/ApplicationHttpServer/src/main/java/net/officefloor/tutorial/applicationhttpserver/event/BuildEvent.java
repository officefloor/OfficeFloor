package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.plugin.variable.Out;

/**
 * Builds the {@link Event} from the {@link EventRequest}.
 * 
 * @author Daniel Sagenschneider
 */
public class BuildEvent {

	public void build(EventRequest request, Out<Event> built) {
		Event event = new Event();
		event.setName(request.name());
		event.setTicketsLeft(request.tickets());
		built.set(event);
	}
}
