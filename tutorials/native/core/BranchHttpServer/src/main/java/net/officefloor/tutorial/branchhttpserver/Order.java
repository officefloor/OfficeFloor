package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.web.HttpObject;

/**
 * Request to order a product.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpObject
public record Order(String product, int quantity) {
}
// END SNIPPET: tutorial
