package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * {@link Hotel} does not have the room.
 * 
 * @author Daniel Sagenschneider
 */
public class RoomNotFoundException extends Exception {
	private static final long serialVersionUID = 1L;

	public RoomNotFoundException(int room) {
		super("No room " + room);
	}
}
