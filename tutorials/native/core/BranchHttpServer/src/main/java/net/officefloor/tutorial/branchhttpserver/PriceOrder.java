package net.officefloor.tutorial.branchhttpserver;

/**
 * Prices the approved {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class PriceOrder {

	private static final int PRICE = 5;

	public OrderResponse price(Order order) {
		return new OrderResponse("APPROVED", "Costs $" + (order.quantity() * PRICE));
	}
}
// END SNIPPET: tutorial
