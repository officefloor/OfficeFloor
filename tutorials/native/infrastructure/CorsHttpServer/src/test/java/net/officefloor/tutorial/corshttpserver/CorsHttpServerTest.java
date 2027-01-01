package net.officefloor.tutorial.corshttpserver;

import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the CORS tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class CorsHttpServerTest {

	// START SNIPPET: tutorial
	private static final String APP = "https://app.example.com";

	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void allowedOrigin() {
		MockWoofResponse response = this.server.send(MockWoofServer.mockRequest("/greeting").header("Origin", APP));
		response.assertJson(200, "Hello");
		response.assertHeader("Access-Control-Allow-Origin", APP);
	}

	@Test
	public void preflight() {
		MockWoofResponse response = this.server.send(MockWoofServer.mockRequest("/greeting").method(HttpMethod.OPTIONS)
				.header("Origin", APP).header("Access-Control-Request-Method", "GET"));
		response.assertResponse(204, "");
		response.assertHeader("Access-Control-Allow-Origin", APP);
		response.assertHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE");
	}

	@Test
	public void otherOrigin() {
		MockWoofResponse response = this.server
				.send(MockWoofServer.mockRequest("/greeting").header("Origin", "https://other.example.com"));
		response.assertJson(200, "Hello");
		assertNull(response.getHeader("Access-Control-Allow-Origin"));
	}
	// END SNIPPET: tutorial

	@Test
	public void sameOrigin() {
		MockWoofResponse response = this.server.send(MockWoofServer.mockRequest("/greeting"));
		response.assertJson(200, "Hello");
		assertNull(response.getHeader("Access-Control-Allow-Origin"));
	}

	// START SNIPPET: error
	@Test
	public void errors() {
		MockWoofResponse failure = this.server.send(MockWoofServer.mockRequest("/failure").header("Origin", APP));
		failure.assertResponse(500, "{\"error\":\"Internal Server Error\"}");
		failure.assertHeader("Access-Control-Allow-Origin", APP);

		MockWoofResponse missing = this.server.send(MockWoofServer.mockRequest("/missing").header("Origin", APP));
		missing.assertStatus(404);
		missing.assertHeader("Access-Control-Allow-Origin", APP);
	}
	// END SNIPPET: error

}
