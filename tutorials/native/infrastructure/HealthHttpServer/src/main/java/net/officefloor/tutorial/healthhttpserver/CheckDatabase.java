package net.officefloor.tutorial.healthhttpserver;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

/**
 * Checks that the database can be used.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CheckDatabase {

	public void check(DataSource dataSource) throws SQLException {
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			statement.setQueryTimeout(2);
			statement.executeQuery("SELECT 1 FROM MESSAGE WHERE ID = 0");
		}
	}
}
// END SNIPPET: tutorial
