package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.plugin.clazz.Qualified;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the qualifier tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class QualifierHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void reset(@Qualified("shop") DataSource shop, @Archive DataSource archive) throws SQLException {
		delete(shop, "DELETE FROM PURCHASE WHERE ID > 2");
		delete(archive, "DELETE FROM PURCHASE WHERE ID > 1");
	}

	@Test
	public void qualifyField() {
		this.server.send(MockWoofServer.mockRequest("/purchases")).assertJson(200,
				new Purchases(List.of("pen", "ink"), List.of("quill")));
	}

	@Test
	public void qualifyParameter() {
		this.server.send(MockWoofServer.mockRequest("/databases")).assertJson(200, List.of("SHOPDB", "ARCHIVEDB"));
	}

	@Test
	public void addToBoth() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/purchases", new Purchase(3, "nib")))
				.assertJson(200, "Added");
		this.server.send(MockWoofServer.mockRequest("/purchases")).assertJson(200,
				new Purchases(List.of("pen", "ink", "nib"), List.of("quill", "nib")));
	}

	@Test
	public void undoBoth() {
		// Not in the archive, but already in the shop
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/purchases", new Purchase(2, "ink")))
				.assertJson(409, "Duplicate purchase");
		this.server.send(MockWoofServer.mockRequest("/purchases")).assertJson(200,
				new Purchases(List.of("pen", "ink"), List.of("quill")));
	}
	// END SNIPPET: tutorial

	private static void delete(DataSource dataSource, String sql) throws SQLException {
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			statement.executeUpdate(sql);
		}
	}

}
