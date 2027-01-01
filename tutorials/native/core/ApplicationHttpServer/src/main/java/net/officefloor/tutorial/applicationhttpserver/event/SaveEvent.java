package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.plugin.variable.Val;

/**
 * Saves the {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
public class SaveEvent {

	public void save(@Val Event event, EventRepository repository) {
		repository.save(event);
	}
}
