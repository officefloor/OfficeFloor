package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the created {@link Booking}.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithBookingCreated {

	public void respond(@Val Booking booking, @HttpResponse(status = 201) ObjectResponse<BookingResponse> response) {
		response.send(BookingResponse.from(booking));
	}
}
