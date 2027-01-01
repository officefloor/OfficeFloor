package net.officefloor.tutorial.inputhttpserver;

import java.util.List;
import java.util.stream.Stream;

import net.officefloor.web.HttpQueryParameter;
import net.officefloor.web.ObjectResponse;

/**
 * Searches the products.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class SearchProducts {

	private static final List<String> PRODUCTS = List.of("pen", "pencil", "ink", "paper");

	public void search(@HttpQueryParameter("name") String name, @HttpQueryParameter("limit") String limit,
			ObjectResponse<List<String>> response) throws InvalidInputException {
		Stream<String> products = PRODUCTS.stream();
		if (name != null) { // optional, as null when not provided
			products = products.filter((product) -> product.contains(name));
		}
		response.send(products.limit(parseLimit(limit)).toList());
	}

	private static int parseLimit(String limit) throws InvalidInputException {
		if (limit == null) {
			return 10; // default
		}
		try {
			int value = Integer.parseInt(limit);
			if (value > 0) {
				return value;
			}
		} catch (NumberFormatException ex) {
			// Handled below
		}
		throw new InvalidInputException("limit must be a number above 0");
	}
}
// END SNIPPET: tutorial
