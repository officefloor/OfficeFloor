package net.officefloor.tutorial.statehttpserver;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the state tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class StateHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void visits() {

		// First user
		MockWoofResponse first = this.server.send(visit());
		first.assertJson(200, List.of("user 1", "total 1"));

		// Same user, by sending back the session cookie
		this.server.send(visit().cookies(first)).assertJson(200, List.of("user 2", "total 2"));

		// Another user
		this.server.send(visit()).assertJson(200, List.of("user 1", "total 3"));
	}

	private static MockHttpRequestBuilder visit() {
		return MockWoofServer.mockRequest("/visit").method(HttpMethod.POST);
	}
	// END SNIPPET: tutorial

}
