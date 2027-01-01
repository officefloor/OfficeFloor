package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.tutorial.applicationhttpserver.error.InvalidRequestException;

/**
 * Validates the {@link BookingRequest}.
 * 
 * @author Daniel Sagenschneider
 */
public class ValidateBooking {

	public void validate(BookingRequest request) throws InvalidRequestException {
		if (request.tickets() < 1) {
			throw new InvalidRequestException("tickets must be at least 1");
		}
	}
}
