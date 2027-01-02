package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithBook {

	public void respond(@Val Book book, ObjectResponse<BookResponse> response) {
		response.send(BookResponse.from(book));
	}
}
// END SNIPPET: tutorial
