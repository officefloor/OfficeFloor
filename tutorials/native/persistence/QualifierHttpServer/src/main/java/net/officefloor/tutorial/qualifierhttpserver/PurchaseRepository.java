package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import net.officefloor.plugin.clazz.Dependency;
import net.officefloor.plugin.clazz.Qualified;

/**
 * Retrieves the purchases from both databases.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class PurchaseRepository {

	private @Dependency @Qualified("shop") DataSource shop;

	private @Dependency @Archive DataSource archive;

	public List<String> findRecent() throws SQLException {
		return findProducts(this.shop);
	}

	public List<String> findArchived() throws SQLException {
		return findProducts(this.archive);
	}

	private static List<String> findProducts(DataSource dataSource) throws SQLException {
		try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
			ResultSet purchases = statement.executeQuery("SELECT PRODUCT FROM PURCHASE ORDER BY ID");
			List<String> products = new ArrayList<>();
			while (purchases.next()) {
				products.add(purchases.getString("PRODUCT"));
			}
			return products;
		}
	}
}
// END SNIPPET: tutorial
