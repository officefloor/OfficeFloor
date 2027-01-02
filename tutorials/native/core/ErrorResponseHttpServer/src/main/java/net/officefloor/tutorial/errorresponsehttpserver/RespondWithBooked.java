package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the room is booked.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithBooked {

	public void respond(Booking booking, @HttpResponse(status = 201) ObjectResponse<Booking> response) {
		response.send(booking);
	}
}
