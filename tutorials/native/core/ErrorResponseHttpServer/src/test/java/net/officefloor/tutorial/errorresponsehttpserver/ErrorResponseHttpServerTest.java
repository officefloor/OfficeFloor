package net.officefloor.tutorial.errorresponsehttpserver;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the error response tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class ErrorResponseHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void booked() {
		this.book("/bookings", "Ada", 102).assertJson(201, new Booking("Ada", 102));
	}

	@Test
	public void invalid() {
		this.book("/bookings", "", 102).assertJson(400, new ErrorResponse("guest is required"));
	}

	@Test
	public void notFound() {
		this.book("/bookings", "Ada", 999).assertJson(404, new ErrorResponse("No room 999"));
	}

	@Test
	public void globalHandler() {
		this.book("/bookings", "Ada", 101).assertJson(409, new ErrorResponse("Room 101 is taken"));
	}

	@Test
	public void endpointHandlerBeforeGlobal() {
		this.book("/bookings/flexible", "Ada", 101).assertJson(409,
				new ErrorResponse("Room 101 is taken, but room 102 is free"));
	}

	@Test
	public void functionHandlerBeforeEndpoint() {
		this.book("/bookings/waiting", "Ada", 101).assertJson(202, "Ada is on the waiting list");
	}

	@Test
	public void httpException() {
		this.server.send(MockWoofServer.mockRequest("/bookings").method(HttpMethod.DELETE)).assertResponse(403,
				"{\"error\":\"Only the manager may cancel all bookings\"}");
	}

	@Test
	public void unhandled() {
		this.server.send(MockWoofServer.mockRequest("/bookings")).assertJson(500,
				new ErrorResponse("Internal Server Error"));
	}

	@Test
	public void notJson() {
		this.server.send(MockWoofServer.mockRequest("/bookings").method(HttpMethod.POST)
				.header("Content-Type", "application/json").entity("not json"))
				.assertJson(400, new ErrorResponse("Invalid JSON at line 1, column 1"));
	}

	private MockWoofResponse book(String path, String guest, int room) {
		return this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, path, new Booking(guest, room)));
	}
	// END SNIPPET: tutorial

}
