package net.officefloor.tutorial.governancehttpserver;

import net.officefloor.web.HttpObject;

/**
 * Price of a product.
 * 
 * @author Daniel Sagenschneider
 */
@HttpObject
public record Price(String product, int amount) {
}
