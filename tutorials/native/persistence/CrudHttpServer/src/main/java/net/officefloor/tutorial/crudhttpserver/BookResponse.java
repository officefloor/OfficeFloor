package net.officefloor.tutorial.crudhttpserver;

/**
 * Response of a {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public record BookResponse(Long id, String title, String author) {

	public static BookResponse from(Book book) {
		return new BookResponse(book.getId(), book.getTitle(), book.getAuthor());
	}
}
// END SNIPPET: tutorial
