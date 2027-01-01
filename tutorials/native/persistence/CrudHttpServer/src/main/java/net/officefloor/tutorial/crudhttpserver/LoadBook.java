package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Out;
import net.officefloor.web.HttpPathParameter;

/**
 * Loads the {@link Book} of the path.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class LoadBook {

	public void load(@HttpPathParameter("id") String id, BookRepository repository, Out<Book> loaded)
			throws BookNotFoundException {
		Book book = isNumber(id) ? repository.findById(Long.parseLong(id)) : null;
		if (book == null) {
			throw new BookNotFoundException(id);
		}
		loaded.set(book);
	}

	private static boolean isNumber(String id) {
		return id.matches("\\d{1,18}");
	}
}
// END SNIPPET: tutorial
