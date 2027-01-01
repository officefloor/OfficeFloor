package net.officefloor.tutorial.crudhttpserver;

import java.io.IOException;

import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * Responds successfully with no content.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithNoContent {

	public void respond(ServerHttpConnection connection) throws IOException {
		connection.getResponse().setStatus(HttpStatus.NO_CONTENT);
	}
}
// END SNIPPET: tutorial
