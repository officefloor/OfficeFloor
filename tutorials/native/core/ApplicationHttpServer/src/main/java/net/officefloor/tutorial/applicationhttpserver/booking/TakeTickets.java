package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Val;
import net.officefloor.tutorial.applicationhttpserver.event.Event;

/**
 * Takes the tickets from the {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class TakeTickets {

	public void take(BookingRequest request, @Val Event event) throws SoldOutException {
		if (request.tickets() > event.getTicketsLeft()) {
			throw new SoldOutException(event.getTicketsLeft());
		}
		event.setTicketsLeft(event.getTicketsLeft() - request.tickets());
	}
}
// END SNIPPET: tutorial
