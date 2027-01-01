package net.officefloor.tutorial.applicationhttpserver.booking;

/**
 * Response of a {@link Booking}.
 * 
 * @author Daniel Sagenschneider
 */
public record BookingResponse(Long id, String event, int tickets) {

	public static BookingResponse from(Booking booking) {
		return new BookingResponse(booking.getId(), booking.getEvent().getName(), booking.getTickets());
	}
}
