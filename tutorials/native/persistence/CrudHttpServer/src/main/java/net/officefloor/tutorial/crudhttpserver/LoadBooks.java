package net.officefloor.tutorial.crudhttpserver;

import java.util.List;

import net.officefloor.plugin.variable.Out;

/**
 * Loads all the {@link Book} instances.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class LoadBooks {

	public void load(BookRepository repository, Out<List<Book>> books) {
		books.set(repository.findAll());
	}
}
// END SNIPPET: tutorial
