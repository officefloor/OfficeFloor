package net.officefloor.tutorial.crudhttpserver;

import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.flyway.test.FlywayEnableCleanExtension;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofResponse;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the CRUD tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class CrudHttpServerTest {

	private static final BookResponse EMMA = new BookResponse(1L, "Emma", "Jane Austen");

	private static final BookResponse DRACULA = new BookResponse(2L, "Dracula", "Bram Stoker");

	public final @RegisterExtension FlywayEnableCleanExtension enableClean = new FlywayEnableCleanExtension();

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void setup(Flyway flyway) {
		flyway.clean();
		flyway.migrate();
	}

	@Test
	public void list() {
		this.send(HttpMethod.GET, "/books").assertJson(200, List.of(EMMA, DRACULA));
	}

	@Test
	public void create() {
		BookResponse created = new BookResponse(3L, "Persuasion", "Jane Austen");
		this.send(HttpMethod.POST, "/books", "Persuasion", "Jane Austen").assertJson(201, created);
		this.send(HttpMethod.GET, "/books/3").assertJson(200, created);
	}

	@Test
	public void read() {
		this.send(HttpMethod.GET, "/books/1").assertJson(200, EMMA);
	}

	@Test
	public void update() {
		BookResponse updated = new BookResponse(1L, "Emma (2nd edition)", "Jane Austen");
		this.send(HttpMethod.PUT, "/books/1", "Emma (2nd edition)", "Jane Austen").assertJson(200, updated);
		this.send(HttpMethod.GET, "/books").assertJson(200, List.of(updated, DRACULA));
	}

	@Test
	public void delete() {
		this.send(HttpMethod.DELETE, "/books/1").assertResponse(204, "");
		this.send(HttpMethod.GET, "/books").assertJson(200, List.of(DRACULA));
	}

	@Test
	public void notFound() {
		ErrorResponse notFound = new ErrorResponse("No book 99");
		this.send(HttpMethod.GET, "/books/99").assertJson(404, notFound);
		this.send(HttpMethod.PUT, "/books/99", "Title", "Author").assertJson(404, notFound);
		this.send(HttpMethod.DELETE, "/books/99").assertJson(404, notFound);
		this.send(HttpMethod.GET, "/books/emma").assertJson(404, new ErrorResponse("No book emma"));
	}

	@Test
	public void invalid() {
		this.send(HttpMethod.POST, "/books", "", "Author").assertJson(400, new ErrorResponse("title is required"));
		this.send(HttpMethod.PUT, "/books/1", "Title", null).assertJson(400, new ErrorResponse("author is required"));
		this.send(HttpMethod.GET, "/books").assertJson(200, List.of(EMMA, DRACULA)); // nothing changed
	}

	private MockWoofResponse send(HttpMethod method, String path) {
		return this.server.send(MockWoofServer.mockRequest(path).method(method));
	}

	private MockWoofResponse send(HttpMethod method, String path, String title, String author) {
		return this.server.send(MockWoofServer.mockJsonRequest(method, path, new BookRequest(title, author)));
	}
	// END SNIPPET: tutorial

}
