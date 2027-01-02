package net.officefloor.tutorial.transactionhttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Handles the exceptions specific to the transfer endpoint.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class TransferExceptionHandler {

	public void declined(@Parameter DeclinedException exception,
			@HttpResponse(status = 402) ObjectResponse<String> response) {
		response.send("Not enough money");
	}

	public void accountClosed(@Parameter AccountClosedException exception,
			@HttpResponse(status = 409) ObjectResponse<String> response) {
		response.send("Account is closed");
	}
}
// END SNIPPET: tutorial
