package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the outcome of the {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithOrder {

	public void respond(@Parameter OrderResponse outcome, ObjectResponse<OrderResponse> response) {
		response.send(outcome);
	}
}
// END SNIPPET: tutorial
