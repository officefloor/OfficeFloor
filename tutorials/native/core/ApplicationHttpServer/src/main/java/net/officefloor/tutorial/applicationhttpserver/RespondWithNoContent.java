package net.officefloor.tutorial.applicationhttpserver;

import java.io.IOException;

import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * Responds successfully with no content.
 * 
 * @author Daniel Sagenschneider
 */
public class RespondWithNoContent {

	public void respond(ServerHttpConnection connection) throws IOException {
		connection.getResponse().setStatus(HttpStatus.NO_CONTENT);
	}
}
