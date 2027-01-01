package net.officefloor.tutorial.applicationhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.flyway.test.FlywayEnableCleanExtension;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.tutorial.applicationhttpserver.booking.BookingRequest;
import net.officefloor.tutorial.applicationhttpserver.booking.BookingResponse;
import net.officefloor.tutorial.applicationhttpserver.error.ErrorResponse;
import net.officefloor.tutorial.applicationhttpserver.event.EventRequest;
import net.officefloor.tutorial.applicationhttpserver.event.EventResponse;
import net.officefloor.web.security.scheme.BasicHttpSecuritySource;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the application.
 * 
 * @author Daniel Sagenschneider
 */
public class ApplicationHttpServerTest {

	public final @RegisterExtension FlywayEnableCleanExtension enableClean = new FlywayEnableCleanExtension();

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void setup(Flyway flyway) {
		flyway.clean();
		flyway.migrate();
		this.post("/events", "olga", new EventRequest("Concert", 5)).assertJson(201,
				new EventResponse(1L, "Concert", 5));
	}

	@Test
	public void createEvent() {
		this.post("/events", null, new EventRequest("Play", 10)).assertStatus(401);
		this.post("/events", "ann", new EventRequest("Play", 10)).assertStatus(403);
		this.post("/events", "olga", new EventRequest("", 10)).assertJson(400, new ErrorResponse("name is required"));
		this.assertTicketsLeft(5); // only the one event
	}

	@Test
	public void book() {
		this.book("ann", 2).assertJson(201, new BookingResponse(1L, "Concert", 2));
		this.assertTicketsLeft(3);
		this.send(HttpMethod.GET, "/bookings", "ann").assertJson(200,
				List.of(new BookingResponse(1L, "Concert", 2)));
		this.send(HttpMethod.GET, "/bookings", "bob").assertJson(200, List.of());
	}

	@Test
	public void refuseBooking() {
		this.book(null, 1).assertStatus(401);
		this.book("ann", 0).assertJson(400, new ErrorResponse("tickets must be at least 1"));
		this.book("ann", 6).assertJson(409, new ErrorResponse("Only 5 tickets left"));
		this.post("/events/99/bookings", "ann", new BookingRequest(1)).assertJson(404, new ErrorResponse("No event 99"));
		this.assertTicketsLeft(5);
	}

	@Test
	public void cancel() {
		this.book("ann", 2).assertStatus(201);
		this.send(HttpMethod.DELETE, "/bookings/1", "bob").assertJson(404, new ErrorResponse("No booking 1"));
		this.assertTicketsLeft(3);
		this.send(HttpMethod.DELETE, "/bookings/1", "ann").assertResponse(204, "");
		this.assertTicketsLeft(5);
	}
	// END SNIPPET: tutorial

	// START SNIPPET: together
	@Test
	public void neverOverbook() throws Exception {
		ExecutorService guests = Executors.newFixedThreadPool(10);
		try {
			List<Future<Integer>> bookings = new ArrayList<>();
			for (int i = 0; i < 10; i++) {
				bookings.add(guests.submit(() -> this.book("ann", 1).getStatus().getStatusCode()));
			}
			int booked = 0;
			for (Future<Integer> booking : bookings) {
				int status = booking.get();
				assertTrue((status == 201) || (status == 409), "Incorrect status " + status);
				booked += (status == 201) ? 1 : 0;
			}
			assertEquals(5, booked, "Should only book the tickets available");
			this.assertTicketsLeft(0);
		} finally {
			guests.shutdown();
		}
	}
	// END SNIPPET: together

	@Test
	public void documented() {
		String document = this.server.send(MockWoofServer.mockRequest("/openapi.json")).getEntity(null);
		for (String path : List.of("/events", "/events/{eventId}/bookings", "/bookings", "/bookings/{bookingId}")) {
			assertTrue(document.contains("\"" + path + "\""), "Should document " + path);
		}
	}

	// START SNIPPET: helpers
	private void assertTicketsLeft(int ticketsLeft) {
		this.send(HttpMethod.GET, "/events", null).assertJson(200,
				List.of(new EventResponse(1L, "Concert", ticketsLeft)));
	}

	private MockWoofResponse book(String user, int tickets) {
		return this.post("/events/1/bookings", user, new BookingRequest(tickets));
	}

	private MockWoofResponse post(String path, String user, Object body) {
		return this.server.send(as(user, MockWoofServer.mockJsonRequest(HttpMethod.POST, path, body)));
	}

	private MockWoofResponse send(HttpMethod method, String path, String user) {
		return this.server.send(as(user, MockWoofServer.mockRequest(path).method(method)));
	}

	private static MockHttpRequestBuilder as(String user, MockHttpRequestBuilder request) {
		return (user == null) ? request
				: request.header("Authorization",
						BasicHttpSecuritySource.createAuthorizationHttpHeaderValue(user, user + "-password"));
	}
	// END SNIPPET: helpers

}
