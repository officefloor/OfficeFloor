package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.tutorial.applicationhttpserver.error.ErrorResponse;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that there are not enough tickets left.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleSoldOut {

	public void handle(@Parameter SoldOutException exception,
			@HttpResponse(status = 409) ObjectResponse<ErrorResponse> response) {
		response.send(new ErrorResponse(exception.getMessage()));
	}
}
