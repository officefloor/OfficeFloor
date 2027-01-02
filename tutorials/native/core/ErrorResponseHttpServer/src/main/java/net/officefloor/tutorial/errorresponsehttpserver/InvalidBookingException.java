package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * {@link Booking} is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class InvalidBookingException extends Exception {
	private static final long serialVersionUID = 1L;

	public InvalidBookingException(String message) {
		super(message);
	}
}
