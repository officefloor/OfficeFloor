package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Out;
import net.officefloor.plugin.variable.Val;
import net.officefloor.tutorial.applicationhttpserver.event.Event;
import net.officefloor.tutorial.applicationhttpserver.user.Guest;

/**
 * Builds the {@link Booking} for the {@link Guest}.
 * 
 * @author Daniel Sagenschneider
 */
public class BuildBooking {

	public void build(BookingRequest request, @Val Event event, @Val Guest guest, Out<Booking> built) {
		Booking booking = new Booking();
		booking.setEvent(event);
		booking.setGuest(guest.name());
		booking.setTickets(request.tickets());
		built.set(booking);
	}
}
