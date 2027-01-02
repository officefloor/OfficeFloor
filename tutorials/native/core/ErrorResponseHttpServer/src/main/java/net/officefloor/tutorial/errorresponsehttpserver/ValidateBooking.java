package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Validates the {@link Booking}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ValidateBooking {

	public void validate(Booking booking) throws InvalidBookingException {
		if ((booking.guest() == null) || booking.guest().isBlank()) {
			throw new InvalidBookingException("guest is required");
		}
	}
}
// END SNIPPET: tutorial
