package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Adds the guest to the waiting list for the room.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class AddToWaitingList {

	public void add(@Parameter RoomTakenException exception, Booking booking,
			@HttpResponse(status = 202) ObjectResponse<String> response) {
		response.send(booking.guest() + " is on the waiting list");
	}
}
// END SNIPPET: tutorial
