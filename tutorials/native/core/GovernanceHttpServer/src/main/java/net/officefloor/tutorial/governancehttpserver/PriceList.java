package net.officefloor.tutorial.governancehttpserver;

import java.util.ArrayList;
import java.util.List;

/**
 * Prices of the products.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class PriceList implements Auditable {

	private final List<String> changes = new ArrayList<>();

	public void change(Price price) {
		// Production code would also store the price
		this.changes.add(price.product() + " to $" + price.amount());
	}

	@Override
	public List<String> getChanges() {
		return this.changes;
	}
}
// END SNIPPET: tutorial
