package net.officefloor.tutorial.inputhttpserver;

import net.officefloor.web.HttpCookieParameter;
import net.officefloor.web.HttpHeaderParameter;
import net.officefloor.web.ObjectResponse;

/**
 * Greets in the language of the user.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class Greet {

	public void greet(@HttpHeaderParameter("Accept-Language") String language,
			@HttpCookieParameter("nickname") String nickname, ObjectResponse<String> response) {
		String greeting = ((language != null) && language.startsWith("fr")) ? "Bonjour" : "Hello";
		response.send(nickname == null ? greeting : greeting + " " + nickname);
	}
}
// END SNIPPET: tutorial
