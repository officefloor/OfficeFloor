package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Books the room.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class BookRoom {

	public void book(Booking booking, Hotel hotel) throws RoomNotFoundException, RoomTakenException {
		hotel.book(booking.room());
	}
}
// END SNIPPET: tutorial
