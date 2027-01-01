package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.Connection;
import java.sql.SQLException;

import net.officefloor.plugin.clazz.Qualified;
import net.officefloor.web.ObjectResponse;

/**
 * Adds the {@link Purchase} to the shop.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class AddToShop {

	public void add(Purchase purchase, @Qualified("shop") Connection shop, ObjectResponse<String> response)
			throws SQLException, DuplicatePurchaseException {
		InsertPurchase.insert(shop, purchase);
		response.send("Added");
	}
}
// END SNIPPET: tutorial
