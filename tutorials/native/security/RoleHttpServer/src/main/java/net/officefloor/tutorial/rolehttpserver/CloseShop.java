package net.officefloor.tutorial.rolehttpserver;

import net.officefloor.web.ObjectResponse;
import net.officefloor.web.security.HttpAccess;

/**
 * Closes the shop.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CloseShop {

	@HttpAccess(ifRole = "manager")
	public void close(ObjectResponse<String> response) {
		response.send("Closed");
	}
}
// END SNIPPET: tutorial
