package net.officefloor.tutorial.applicationhttpserver.booking;

import java.util.List;

import jakarta.persistence.EntityManager;
import net.officefloor.plugin.clazz.Dependency;

/**
 * Stores the {@link Booking} instances.
 * 
 * @author Daniel Sagenschneider
 */
public class BookingRepository {

	private @Dependency EntityManager entityManager;

	public List<Booking> findByGuest(String guest) {
		return this.entityManager
				.createQuery("SELECT b FROM Booking b WHERE b.guest = :guest ORDER BY b.id", Booking.class)
				.setParameter("guest", guest).getResultList();
	}

	public Booking findById(long id) {
		return this.entityManager.find(Booking.class, id);
	}

	public void save(Booking booking) {
		this.entityManager.persist(booking);
	}

	public void delete(Booking booking) {
		this.entityManager.remove(booking);
	}
}
