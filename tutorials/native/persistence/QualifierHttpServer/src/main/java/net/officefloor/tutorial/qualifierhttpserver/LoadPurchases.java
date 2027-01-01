package net.officefloor.tutorial.qualifierhttpserver;

import java.sql.SQLException;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the purchases.
 * 
 * @author Daniel Sagenschneider
 */
public class LoadPurchases {

	public void load(PurchaseRepository repository, ObjectResponse<Purchases> response) throws SQLException {
		response.send(new Purchases(repository.findRecent(), repository.findArchived()));
	}
}
