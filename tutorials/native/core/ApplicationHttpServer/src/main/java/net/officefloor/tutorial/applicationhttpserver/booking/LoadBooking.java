package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Out;
import net.officefloor.plugin.variable.Val;
import net.officefloor.tutorial.applicationhttpserver.error.NotFoundException;
import net.officefloor.tutorial.applicationhttpserver.user.Guest;
import net.officefloor.web.HttpPathParameter;

/**
 * Loads the {@link Booking} of the path, if it belongs to the {@link Guest}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class LoadBooking {

	public void load(@HttpPathParameter("bookingId") String id, @Val Guest guest, BookingRepository repository,
			Out<Booking> loaded) throws NotFoundException {
		Booking booking = id.matches("\\d{1,18}") ? repository.findById(Long.parseLong(id)) : null;
		if ((booking == null) || !booking.getGuest().equals(guest.name())) {
			throw new NotFoundException("No booking " + id); // same for both, so does not reveal others' bookings
		}
		loaded.set(booking);
	}
}
// END SNIPPET: tutorial
