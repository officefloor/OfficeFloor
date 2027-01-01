package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import javax.sql.DataSource;

import net.officefloor.plugin.clazz.Qualified;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the name of each database.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class NameDatabases {

	public void name(@Qualified("shop") DataSource shop, @Archive DataSource archive,
			ObjectResponse<List<String>> response) throws SQLException {
		response.send(List.of(nameOf(shop), nameOf(archive)));
	}
	// END SNIPPET: tutorial

	private static String nameOf(DataSource dataSource) throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			return connection.getCatalog();
		}
	}
}
