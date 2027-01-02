package net.officefloor.tutorial.crudhttpserver;

/**
 * Validates the {@link BookRequest}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ValidateBook {

	public void validate(BookRequest request) throws InvalidBookException {
		if (isBlank(request.title())) {
			throw new InvalidBookException("title is required");
		}
		if (isBlank(request.author())) {
			throw new InvalidBookException("author is required");
		}
	}

	private static boolean isBlank(String value) {
		return (value == null) || value.isBlank();
	}
}
// END SNIPPET: tutorial
