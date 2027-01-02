package net.officefloor.tutorial.applicationhttpserver.event;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import net.officefloor.plugin.clazz.Dependency;

/**
 * Stores the {@link Event} instances.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class EventRepository {

	private @Dependency EntityManager entityManager;

	public List<Event> findAll() {
		return this.entityManager.createQuery("SELECT e FROM Event e ORDER BY e.id", Event.class).getResultList();
	}

	/**
	 * Others changing the same {@link Event} wait until this transaction completes.
	 */
	public Event findToChange(long id) {
		return this.entityManager.find(Event.class, id, LockModeType.PESSIMISTIC_WRITE);
	}

	public void save(Event event) {
		this.entityManager.persist(event);
	}
}
// END SNIPPET: tutorial
