package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Val;

/**
 * Deletes the {@link Booking}.
 * 
 * @author Daniel Sagenschneider
 */
public class DeleteBooking {

	public void delete(@Val Booking booking, BookingRepository repository) {
		repository.delete(booking);
	}
}
