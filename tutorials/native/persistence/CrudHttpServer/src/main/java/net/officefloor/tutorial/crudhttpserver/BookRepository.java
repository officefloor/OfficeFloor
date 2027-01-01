package net.officefloor.tutorial.crudhttpserver;

import java.util.List;

import jakarta.persistence.EntityManager;
import net.officefloor.plugin.clazz.Dependency;

/**
 * Stores the {@link Book} instances.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class BookRepository {

	private @Dependency EntityManager entityManager;

	public List<Book> findAll() {
		return this.entityManager.createQuery("SELECT b FROM Book b ORDER BY b.id", Book.class).getResultList();
	}

	public Book findById(long id) {
		return this.entityManager.find(Book.class, id);
	}

	public void save(Book book) {
		this.entityManager.persist(book);
	}

	public void delete(Book book) {
		this.entityManager.remove(book);
	}
}
// END SNIPPET: tutorial
