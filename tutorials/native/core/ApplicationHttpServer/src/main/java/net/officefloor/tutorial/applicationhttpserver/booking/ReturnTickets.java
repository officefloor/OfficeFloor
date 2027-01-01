package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Val;
import net.officefloor.tutorial.applicationhttpserver.event.Event;
import net.officefloor.tutorial.applicationhttpserver.event.EventRepository;

/**
 * Returns the tickets of the {@link Booking} to the {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
public class ReturnTickets {

	public void giveBack(@Val Booking booking, EventRepository repository) {
		Event event = repository.findToChange(booking.getEvent().getId());
		event.setTicketsLeft(event.getTicketsLeft() + booking.getTickets());
	}
}
