package net.officefloor.tutorial.governancehttpserver;

/**
 * Changes the {@link Price}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ChangePrice {

	public void change(Price price, PriceList prices) {
		prices.change(price);
	}
}
// END SNIPPET: tutorial
