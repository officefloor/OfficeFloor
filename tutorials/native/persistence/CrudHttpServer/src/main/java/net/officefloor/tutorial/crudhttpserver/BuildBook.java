package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Out;

/**
 * Builds a new {@link Book} from the {@link BookRequest}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class BuildBook {

	public void build(BookRequest request, Out<Book> built) {
		Book book = new Book();
		book.setTitle(request.title());
		book.setAuthor(request.author());
		built.set(book);
	}
}
// END SNIPPET: tutorial
