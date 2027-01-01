package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Room is already taken.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RoomTakenException extends Exception {
	private static final long serialVersionUID = 1L;

	public RoomTakenException(int room) {
		super("Room " + room + " is taken");
	}
}
// END SNIPPET: tutorial
