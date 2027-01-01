package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;

/**
 * Asks the manager to review the {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class AskManager {

	public OrderResponse ask(@Parameter String reason) {
		// Production code would send the order to the manager
		return new OrderResponse("REVIEW", reason);
	}
}
// END SNIPPET: tutorial
