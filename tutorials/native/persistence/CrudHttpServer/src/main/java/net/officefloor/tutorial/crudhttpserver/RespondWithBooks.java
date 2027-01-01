package net.officefloor.tutorial.crudhttpserver;

import java.util.List;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the {@link Book} instances.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithBooks {

	public void respond(@Val List<Book> books, ObjectResponse<List<BookResponse>> response) {
		response.send(books.stream().map(BookResponse::from).toList());
	}
}
// END SNIPPET: tutorial
