package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Val;

/**
 * Saves the {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class SaveBook {

	public void save(@Val Book book, BookRepository repository) {
		repository.save(book);
	}
}
// END SNIPPET: tutorial
