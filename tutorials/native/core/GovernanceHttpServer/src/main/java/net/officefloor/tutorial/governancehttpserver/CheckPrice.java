package net.officefloor.tutorial.governancehttpserver;

/**
 * Checks the {@link Price}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CheckPrice {

	public void check(Price price) throws PriceTooLowException {
		if (price.amount() < 1) {
			throw new PriceTooLowException();
		}
	}
}
// END SNIPPET: tutorial
