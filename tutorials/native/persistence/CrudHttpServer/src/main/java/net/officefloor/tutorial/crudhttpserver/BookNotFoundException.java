package net.officefloor.tutorial.crudhttpserver;

/**
 * No {@link Book} for the identifier.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class BookNotFoundException extends Exception {
	private static final long serialVersionUID = 1L;

	public BookNotFoundException(String id) {
		super("No book " + id);
	}
}
// END SNIPPET: tutorial
