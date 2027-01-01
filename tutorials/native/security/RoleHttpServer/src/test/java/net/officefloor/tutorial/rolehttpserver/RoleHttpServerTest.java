package net.officefloor.tutorial.rolehttpserver;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.web.security.scheme.BasicHttpSecuritySource;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the role tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class RoleHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void anyone() {
		this.send(HttpMethod.GET, "/hours", null).assertJson(200, "9 to 5");
	}

	@Test
	public void loggedIn() {
		this.send(HttpMethod.GET, "/profile", "cat").assertJson(200, "cat");
		this.send(HttpMethod.GET, "/profile", "ann").assertJson(200, "ann (manager)");
		this.send(HttpMethod.GET, "/profile", null).assertStatus(401);
	}

	@Test
	public void allBelowPath() {
		this.send(HttpMethod.GET, "/staff/roster", "sam").assertJson(200, "Sam works Monday");
		this.send(HttpMethod.GET, "/staff/roster", "ann").assertJson(200, "Sam works Monday");
		this.send(HttpMethod.GET, "/staff/roster", "cat").assertStatus(403);
		this.send(HttpMethod.GET, "/staff/roster", null).assertStatus(401);
	}

	@Test
	public void oneEndpoint() {
		this.send(HttpMethod.GET, "/staff/pay", "ann").assertJson(200, "Sam is paid $30 an hour");
		this.send(HttpMethod.GET, "/staff/pay", "sam").assertStatus(403);
	}

	@Test
	public void oneFunction() {
		this.send(HttpMethod.POST, "/close", "ann").assertJson(200, "Closed");
		this.send(HttpMethod.POST, "/close", "sam").assertStatus(403);
		this.send(HttpMethod.POST, "/close", null).assertStatus(401);
	}

	@Test
	public void wrongPassword() {
		this.server.send(MockWoofServer.mockRequest("/profile").header("Authorization",
				BasicHttpSecuritySource.createAuthorizationHttpHeaderValue("ann", "wrong"))).assertStatus(401);
	}

	private MockWoofResponse send(HttpMethod method, String path, String user) {
		MockHttpRequestBuilder request = MockWoofServer.mockRequest(path).method(method);
		if (user != null) {
			request.header("Authorization",
					BasicHttpSecuritySource.createAuthorizationHttpHeaderValue(user, user + "-password"));
		}
		return this.server.send(request);
	}
	// END SNIPPET: tutorial

}
