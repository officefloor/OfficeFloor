package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the created {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithBookCreated {

	public void respond(@Val Book book, @HttpResponse(status = 201) ObjectResponse<BookResponse> response) {
		response.send(BookResponse.from(book));
	}
}
// END SNIPPET: tutorial
