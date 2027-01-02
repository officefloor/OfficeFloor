package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Handles an invalid {@link Booking} for every endpoint.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class HandleInvalidBooking {

	public void handle(@Parameter InvalidBookingException exception,
			@HttpResponse(status = 400) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
// END SNIPPET: tutorial
