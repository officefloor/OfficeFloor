package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Fails in a way not expected.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class LoadBookings {

	public void load() {
		throw new IllegalStateException("Booking system is down");
	}
}
// END SNIPPET: tutorial
