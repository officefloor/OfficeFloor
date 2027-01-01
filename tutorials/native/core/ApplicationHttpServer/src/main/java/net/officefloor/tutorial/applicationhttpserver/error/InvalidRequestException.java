package net.officefloor.tutorial.applicationhttpserver.error;

/**
 * Request is not valid.
 * 
 * @author Daniel Sagenschneider
 */
public class InvalidRequestException extends Exception {
	private static final long serialVersionUID = 1L;

	public InvalidRequestException(String message) {
		super(message);
	}
}
