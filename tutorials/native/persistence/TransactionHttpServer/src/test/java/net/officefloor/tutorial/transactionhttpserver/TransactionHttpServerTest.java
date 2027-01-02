package net.officefloor.tutorial.transactionhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.flyway.test.FlywayEnableCleanExtension;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the JDBC transaction tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class TransactionHttpServerTest {

	public final @RegisterExtension FlywayEnableCleanExtension enableClean = new FlywayEnableCleanExtension();

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void setup(Flyway flyway) {
		flyway.clean();
		flyway.migrate();
	}

	@Test
	public void transfer(DataSource dataSource) throws Exception {
		this.doTransfer("savings", "1234", "holiday", 30, 200, "Transferred");
		assertAccount(dataSource, "savings", 70, 0, 0);
		assertAccount(dataSource, "holiday", 30, 0, 0);
	}

	@Test
	public void endpointHandlerKeepsChanges(DataSource dataSource) throws Exception {
		this.doTransfer("savings", "1234", "holiday", 500, 402, "Not enough money");
		assertAccount(dataSource, "savings", 100, 0, 1); // declined is counted
		assertAccount(dataSource, "holiday", 0, 0, 0);
	}

	@Test
	public void endpointHandlerUndoesChanges(DataSource dataSource) throws Exception {
		this.doTransfer("savings", "1234", "old", 30, 409, "Account is closed");
		assertAccount(dataSource, "savings", 100, 0, 0); // withdrawal is undone
	}

	@Test
	public void globalHandlerKeepsChanges(DataSource dataSource) throws Exception {
		this.doTransfer("savings", "0000", "holiday", 30, 403, "Incorrect PIN");
		assertAccount(dataSource, "savings", 100, 1, 0); // failed PIN is counted
		assertAccount(dataSource, "holiday", 0, 0, 0);
	}

	@Test
	public void globalHandlerUndoesChanges(DataSource dataSource) throws Exception {
		this.doTransfer("savings", "1234", "missing", 30, 404, "No such account");
		assertAccount(dataSource, "savings", 100, 0, 0); // withdrawal is undone
	}

	private void doTransfer(String from, String pin, String to, int amount, int status, String message) {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/transfer", new Transfer(from, pin, to, amount)))
				.assertJson(status, message);
	}

	private static void assertAccount(DataSource dataSource, String id, int balance, int failedPins, int declined)
			throws SQLException {
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			ResultSet account = statement.executeQuery("SELECT * FROM ACCOUNT WHERE ID = '" + id + "'");
			assertTrue(account.next(), "Should have account " + id);
			assertEquals(balance, account.getInt("BALANCE"), "Incorrect balance of " + id);
			assertEquals(failedPins, account.getInt("FAILED_PINS"), "Incorrect failed PINs of " + id);
			assertEquals(declined, account.getInt("DECLINED"), "Incorrect declined of " + id);
		}
	}
	// END SNIPPET: tutorial

}
