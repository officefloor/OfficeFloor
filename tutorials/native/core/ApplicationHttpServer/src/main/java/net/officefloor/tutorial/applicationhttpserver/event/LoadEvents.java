package net.officefloor.tutorial.applicationhttpserver.event;

import java.util.List;

import net.officefloor.plugin.variable.Out;

/**
 * Loads all the {@link Event} instances.
 * 
 * @author Daniel Sagenschneider
 */
public class LoadEvents {

	public void load(EventRepository repository, Out<List<Event>> events) {
		events.set(repository.findAll());
	}
}
