package net.officefloor.tutorial.qualifierhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the purchase already exists.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleDuplicatePurchase {

	public void handle(@Parameter DuplicatePurchaseException exception,
			@HttpResponse(status = 409) ObjectResponse<String> response) {
		response.send("Duplicate purchase");
	}
}
