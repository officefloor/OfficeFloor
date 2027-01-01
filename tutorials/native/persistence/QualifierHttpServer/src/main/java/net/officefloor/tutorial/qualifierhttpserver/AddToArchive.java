package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Adds the {@link Purchase} to the archive.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class AddToArchive {

	public void add(Purchase purchase, @Archive Connection archive) throws SQLException, DuplicatePurchaseException {
		InsertPurchase.insert(archive, purchase);
	}
}
// END SNIPPET: tutorial
