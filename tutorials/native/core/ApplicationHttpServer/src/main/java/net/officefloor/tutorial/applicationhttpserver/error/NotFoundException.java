package net.officefloor.tutorial.applicationhttpserver.error;

/**
 * What is requested does not exist.
 * 
 * @author Daniel Sagenschneider
 */
public class NotFoundException extends Exception {
	private static final long serialVersionUID = 1L;

	public NotFoundException(String message) {
		super(message);
	}
}
