package net.officefloor.tutorial.inputhttpserver;

/**
 * Input of the request is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class InvalidInputException extends Exception {
	private static final long serialVersionUID = 1L;

	public InvalidInputException(String message) {
		super(message);
	}
}
