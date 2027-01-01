package net.officefloor.tutorial.applicationhttpserver.event;

/**
 * Response of an {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
public record EventResponse(Long id, String name, int ticketsLeft) {

	public static EventResponse from(Event event) {
		return new EventResponse(event.getId(), event.getName(), event.getTicketsLeft());
	}
}
