package net.officefloor.tutorial.applicationhttpserver.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import net.officefloor.tutorial.applicationhttpserver.event.Event;

/**
 * Tests {@link TakeTickets}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class TakeTicketsTest {

	private final Event event = new Event();

	@Test
	public void take() throws Exception {
		this.event.setTicketsLeft(5);
		new TakeTickets().take(new BookingRequest(5), this.event);
		assertEquals(0, this.event.getTicketsLeft());
	}

	@Test
	public void soldOut() {
		this.event.setTicketsLeft(5);
		assertThrows(SoldOutException.class, () -> new TakeTickets().take(new BookingRequest(6), this.event));
		assertEquals(5, this.event.getTicketsLeft());
	}
}
// END SNIPPET: tutorial
