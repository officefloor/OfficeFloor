package net.officefloor.tutorial.applicationhttpserver.booking;

import net.officefloor.web.HttpObject;

/**
 * Request to book tickets.
 * 
 * @author Daniel Sagenschneider
 */
@HttpObject
public record BookingRequest(int tickets) {
}
