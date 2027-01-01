package net.officefloor.tutorial.applicationhttpserver.user;

import net.officefloor.plugin.variable.Out;
import net.officefloor.web.security.HttpAccessControl;

/**
 * Identifies the {@link Guest}, requiring them to be logged in.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class IdentifyGuest {

	public void identify(HttpAccessControl user, Out<Guest> guest) {
		guest.set(new Guest(user.getPrincipal().getName()));
	}
}
// END SNIPPET: tutorial
