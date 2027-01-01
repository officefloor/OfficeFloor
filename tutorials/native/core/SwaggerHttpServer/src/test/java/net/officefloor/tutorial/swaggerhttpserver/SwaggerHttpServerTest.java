package net.officefloor.tutorial.swaggerhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import net.officefloor.OfficeFloorMain;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.web.security.scheme.BasicHttpSecuritySource;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

public class SwaggerHttpServerTest {

	public static void main(String[] args) throws Exception {
		OfficeFloorMain.main(args);
	}

	@RegisterExtension
	public MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void openApiJson() throws Exception {
		String body = this.server.send(MockWoofServer.mockRequest("/openapi.json")).getEntity(null);
		OpenAPI openApi = Json.mapper().readValue(body, OpenAPI.class);
		assertEquals(5, openApi.getPaths().size(), "Incorrect number of paths");
	}

	// START SNIPPET: tutorial
	@Test
	public void documented() throws Exception {
		String body = this.server.send(MockWoofServer.mockRequest("/openapi.json")).getEntity(null);
		OpenAPI openApi = Json.mapper().readValue(body, OpenAPI.class);
		assertEquals("Messages", openApi.getInfo().getTitle());
		assertEquals("1.0", openApi.getInfo().getVersion());

		// Details of the operation
		Operation update = openApi.getPaths().get("/messages/{id}").getPut();
		assertEquals("Update the message", update.getSummary());
		assertEquals("Number of the message", update.getParameters().get(0).getDescription());
		assertEquals(Set.of("200", "404", "500"), update.getResponses().keySet());

		// Only the secure operation requires security
		assertNull(update.getSecurity());
		assertEquals(Set.of("Basic"), openApi.getPaths().get("/secure").getGet().getSecurity().get(0).keySet());
	}
	// END SNIPPET: tutorial

	@Test
	public void update() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.PUT, "/messages/1", new Request(5))).assertJson(200,
				new Response("UPDATED 5"));
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.PUT, "/messages/2", new Request(5))).assertJson(404,
				new ErrorResponse("No such message"));
	}

	@Test
	public void swagger() {
		this.server.send(MockWoofServer.mockRequest("/swagger")).assertStatus(HttpStatus.OK);
	}

	@Test
	public void template() {
		this.server.send(MockWoofServer.mockRequest("/template")).assertResponse(200,
				"<html><body>template</body></html>");
	}

	@Test
	public void get() {
		this.server.send(MockWoofServer.mockRequest("/get?parameter=test")).assertJson(200, new Response("GET test"));
	}

	@Test
	public void post() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/post", new Request(1))).assertJson(200,
				new Response("POST 1"));
	}

	@Test
	public void security() {
		// Ensure secure
		this.server.send(MockWoofServer.mockRequest("/secure")).assertStatus(HttpStatus.UNAUTHORIZED);

		// Ensure can login
		String credentials = BasicHttpSecuritySource.createAuthorizationHttpHeaderValue("test", "test");
		this.server.send(MockWoofServer.mockRequest("/secure").header("authorization", credentials)).assertJson(200,
				new Response("SECURE test"));
	}

}
