package net.officefloor.tutorial.applicationhttpserver.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.Data;

/**
 * Event to book tickets for.
 * 
 * @author Daniel Sagenschneider
 */
@Entity
@Data
public class Event {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	@Column(name = "TICKETS_LEFT")
	private int ticketsLeft;
}
