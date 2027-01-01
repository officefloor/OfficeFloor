package net.officefloor.tutorial.crudhttpserver;

/**
 * {@link BookRequest} is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class InvalidBookException extends Exception {
	private static final long serialVersionUID = 1L;

	public InvalidBookException(String message) {
		super(message);
	}
}
