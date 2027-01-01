package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the {@link Order} is rejected.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RejectOrder {

	public void reject(@Parameter String reason, @HttpResponse(status = 422) ObjectResponse<OrderResponse> response) {
		response.send(new OrderResponse("REJECTED", reason));
	}
}
// END SNIPPET: tutorial
