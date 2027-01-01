package net.officefloor.tutorial.errorresponsehttpserver;

import net.officefloor.web.HttpObject;

/**
 * Request to book a room.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpObject
public record Booking(String guest, int room) {
}
// END SNIPPET: tutorial
