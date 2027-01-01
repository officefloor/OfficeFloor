package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Val;

/**
 * Saves the {@link Booking}.
 * 
 * @author Daniel Sagenschneider
 */
public class SaveBooking {

	public void save(@Val Booking booking, BookingRepository repository) {
		repository.save(booking);
	}
}
