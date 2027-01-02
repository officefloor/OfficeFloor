package net.officefloor.tutorial.applicationhttpserver.booking;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.Data;
import net.officefloor.tutorial.applicationhttpserver.event.Event;

/**
 * Booking of tickets to an {@link Event}.
 * 
 * @author Daniel Sagenschneider
 */
@Entity
@Data
public class Booking {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne
	@JoinColumn(name = "EVENT_ID")
	private Event event;

	private String guest;

	private int tickets;
}
