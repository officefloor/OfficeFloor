package net.officefloor.tutorial.applicationhttpserver.booking;

import java.util.List;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the {@link Booking} instances.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithBookings {

	public void respond(@Val List<Booking> bookings, ObjectResponse<BookingResponse[]> response) {
		response.send(bookings.stream().map(BookingResponse::from).toArray(BookingResponse[]::new));
	}
}
