package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpStatus;

/**
 * Refuses to cancel all the bookings.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CancelBookings {

	public void cancel() {
		throw new HttpException(HttpStatus.FORBIDDEN, null, "{\"error\":\"Only the manager may cancel all bookings\"}");
	}
}
// END SNIPPET: tutorial
