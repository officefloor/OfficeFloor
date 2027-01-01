package net.officefloor.tutorial.governancehttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the {@link Price} is too low.
 * 
 * @author Daniel Sagenschneider
 */
public class HandlePriceTooLow {

	public void handle(@Parameter PriceTooLowException exception,
			@HttpResponse(status = 400) ObjectResponse<String> response) {
		response.send("Price is too low");
	}
}
