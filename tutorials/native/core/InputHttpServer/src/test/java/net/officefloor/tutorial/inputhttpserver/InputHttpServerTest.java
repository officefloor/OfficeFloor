package net.officefloor.tutorial.inputhttpserver;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the request input tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class InputHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void query() {
		this.server.send(MockWoofServer.mockRequest("/products?name=pen&limit=1")).assertJson(200, List.of("pen"));
		this.server.send(MockWoofServer.mockRequest("/products?name=pen")).assertJson(200, List.of("pen", "pencil"));
		this.server.send(MockWoofServer.mockRequest("/products")).assertJson(200,
				List.of("pen", "pencil", "ink", "paper"));
	}

	@Test
	public void invalidQuery() {
		ErrorResponse error = new ErrorResponse("limit must be a number above 0");
		this.server.send(MockWoofServer.mockRequest("/products?limit=many")).assertJson(400, error);
		this.server.send(MockWoofServer.mockRequest("/products?limit=0")).assertJson(400, error);
	}

	@Test
	public void headerAndCookie() {
		this.server.send(MockWoofServer.mockRequest("/greeting")).assertJson(200, "Hello");
		this.server.send(MockWoofServer.mockRequest("/greeting").header("accept-language", "fr-FR").cookie("nickname",
				"Ada")).assertJson(200, "Bonjour Ada");
	}

	@Test
	public void form() {
		this.server.send(form("/contact", "email=ada%40example.com&message=Hi+there")).assertJson(200,
				"ada@example.com said Hi there");
		this.server.send(form("/contact", "message=Hi")).assertJson(400, new ErrorResponse("email is required"));
	}

	@Test
	public void formValue() {
		this.server.send(form("/subscribe", "email=ada%40example.com")).assertJson(200, "Subscribed ada@example.com");
	}

	private static MockHttpRequestBuilder form(String path, String content) {
		return MockWoofServer.mockRequest(path).method(HttpMethod.POST)
				.header("Content-Type", "application/x-www-form-urlencoded").entity(content);
	}
	// END SNIPPET: tutorial

}
