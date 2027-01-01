package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;

/**
 * Inserts the {@link Purchase}.
 * 
 * @author Daniel Sagenschneider
 */
class InsertPurchase {

	static void insert(Connection connection, Purchase purchase) throws SQLException, DuplicatePurchaseException {
		try (PreparedStatement statement = connection
				.prepareStatement("INSERT INTO PURCHASE ( ID, PRODUCT ) VALUES ( ?, ? )")) {
			statement.setInt(1, purchase.id());
			statement.setString(2, purchase.product());
			statement.executeUpdate();
		} catch (SQLIntegrityConstraintViolationException ex) {
			throw new DuplicatePurchaseException();
		}
	}
}
