package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;

/**
 * Takes payment for the {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class TakePayment {

	public void take(@Parameter Order order) throws PaymentDeclinedException {
		// Production code would take payment from the card
		if (order.quantity() > 10) {
			throw new PaymentDeclinedException();
		}
	}
}
// END SNIPPET: tutorial
