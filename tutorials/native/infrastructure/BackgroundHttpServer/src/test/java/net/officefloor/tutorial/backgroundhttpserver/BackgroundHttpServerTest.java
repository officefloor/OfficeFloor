package net.officefloor.tutorial.backgroundhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Tests the background tutorial, with the clean up each hour.
 * 
 * @author Daniel Sagenschneider
 */
public class BackgroundHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void setup(DataSource dataSource) throws SQLException {
		Vouchers.clear(dataSource);
	}

	@Test
	public void runsOnStartUp() {
		String last = this.server.send(MockWoofServer.mockRequest("/cleanup")).getJson(200, String.class);
		assertTrue(last.startsWith("Deleted 0 at "), last);
	}

	@Test
	public void runNow(DataSource dataSource) throws Exception {
		Vouchers.add(dataSource, "OLD", Duration.ofMinutes(-1));
		Vouchers.add(dataSource, "NEW", Duration.ofMinutes(1));
		assertEquals(List.of("NEW", "OLD"), Vouchers.list(dataSource));
		this.server.send(MockWoofServer.mockRequest("/cleanup").method(HttpMethod.POST)).assertJson(202, "Started");
		Vouchers.waitFor(dataSource, List.of("NEW"));
	}
	// END SNIPPET: tutorial

	/// Vouchers in the database.
	static class Vouchers {

		static void clear(DataSource dataSource) throws SQLException {
			try (Connection connection = dataSource.getConnection()) {
				connection.createStatement().executeUpdate("DELETE FROM VOUCHER");
			}
		}

		static void add(DataSource dataSource, String code, Duration expires) throws SQLException {
			try (Connection connection = dataSource.getConnection();
					PreparedStatement statement = connection.prepareStatement("INSERT INTO VOUCHER VALUES ( ?, ? )")) {
				statement.setString(1, code);
				statement.setTimestamp(2, Timestamp.from(Instant.now().plus(expires)));
				statement.executeUpdate();
			}
		}

		static List<String> list(DataSource dataSource) throws SQLException {
			try (Connection connection = dataSource.getConnection()) {
				ResultSet vouchers = connection.createStatement().executeQuery("SELECT CODE FROM VOUCHER ORDER BY CODE");
				List<String> codes = new ArrayList<>();
				while (vouchers.next()) {
					codes.add(vouchers.getString("CODE"));
				}
				return codes;
			}
		}

		static void waitFor(DataSource dataSource, List<String> expected) throws Exception {
			long giveUp = System.currentTimeMillis() + 5000;
			while (!expected.equals(list(dataSource)) && (System.currentTimeMillis() < giveUp)) {
				Thread.sleep(10);
			}
			assertEquals(expected, list(dataSource));
		}
	}

}
