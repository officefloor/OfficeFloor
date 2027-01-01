package net.officefloor.tutorial.inputhttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Receives the {@link Contact}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ReceiveContact {

	public void receive(Contact contact, ObjectResponse<String> response) throws InvalidInputException {
		if (contact.getEmail() == null) {
			throw new InvalidInputException("email is required");
		}
		response.send(contact.getEmail() + " said " + contact.getMessage());
	}
}
// END SNIPPET: tutorial
