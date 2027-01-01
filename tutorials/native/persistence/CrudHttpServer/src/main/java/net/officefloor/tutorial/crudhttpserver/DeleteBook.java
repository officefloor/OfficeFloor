package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Val;

/**
 * Deletes the {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class DeleteBook {

	public void delete(@Val Book book, BookRepository repository) {
		repository.delete(book);
	}
}
// END SNIPPET: tutorial
