package net.officefloor.tutorial.statehttpserver;

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicInteger;

import net.officefloor.web.HttpSessionStateful;

/**
 * Visits of the one user.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpSessionStateful
public class UserVisits implements Serializable {
	private static final long serialVersionUID = 1L;

	private final AtomicInteger visits = new AtomicInteger();

	public int increment() {
		return this.visits.incrementAndGet();
	}
}
// END SNIPPET: tutorial
