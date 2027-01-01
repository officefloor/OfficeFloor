package net.officefloor.tutorial.applicationhttpserver.booking;

import java.util.List;

import net.officefloor.plugin.variable.Out;
import net.officefloor.plugin.variable.Val;
import net.officefloor.tutorial.applicationhttpserver.user.Guest;

/**
 * Loads the {@link Booking} instances of the {@link Guest}.
 * 
 * @author Daniel Sagenschneider
 */
public class LoadBookings {

	public void load(@Val Guest guest, BookingRepository repository, Out<List<Booking>> bookings) {
		bookings.set(repository.findByGuest(guest.name()));
	}
}
