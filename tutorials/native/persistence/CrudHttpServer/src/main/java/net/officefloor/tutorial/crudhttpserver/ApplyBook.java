package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.plugin.variable.Val;

/**
 * Applies the {@link BookRequest} to the loaded {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ApplyBook {

	public void apply(BookRequest request, @Val Book book) {
		book.setTitle(request.title());
		book.setAuthor(request.author());
	}
}
// END SNIPPET: tutorial
