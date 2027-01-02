package net.officefloor.tutorial.applicationhttpserver.booking;

/**
 * Not enough tickets left.
 * 
 * @author Daniel Sagenschneider
 */
public class SoldOutException extends Exception {
	private static final long serialVersionUID = 1L;

	public SoldOutException(int ticketsLeft) {
		super("Only " + ticketsLeft + " tickets left");
	}
}
