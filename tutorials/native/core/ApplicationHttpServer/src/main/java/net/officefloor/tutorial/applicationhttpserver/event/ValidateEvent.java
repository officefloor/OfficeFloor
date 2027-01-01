package net.officefloor.tutorial.applicationhttpserver.event;

import net.officefloor.tutorial.applicationhttpserver.error.InvalidRequestException;

/**
 * Validates the {@link EventRequest}.
 * 
 * @author Daniel Sagenschneider
 */
public class ValidateEvent {

	public void validate(EventRequest request) throws InvalidRequestException {
		if ((request.name() == null) || request.name().isBlank()) {
			throw new InvalidRequestException("name is required");
		}
		if (request.tickets() < 1) {
			throw new InvalidRequestException("tickets must be at least 1");
		}
	}
}
