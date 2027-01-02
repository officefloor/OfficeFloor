package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Hotel with room 101 taken, and room 102 free.
 * 
 * @author Daniel Sagenschneider
 */
public class Hotel {

	public void book(int room) throws RoomNotFoundException, RoomTakenException {
		switch (room) {
		case 101:
			throw new RoomTakenException(room);
		case 102:
			return; // is free
		default:
			throw new RoomNotFoundException(room);
		}
	}

	public int getFreeRoom() {
		return 102;
	}
}
