package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.web.HttpObject;

/**
 * Request to create an {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
@HttpObject
public record EventRequest(String name, int tickets) {
}
