package net.officefloor.tutorial.statehttpserver;

import java.util.concurrent.atomic.AtomicInteger;

import net.officefloor.web.HttpApplicationStateful;

/**
 * Visits of all users.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpApplicationStateful
public class TotalVisits {

	private final AtomicInteger visits = new AtomicInteger();

	public int increment() {
		return this.visits.incrementAndGet();
	}
}
// END SNIPPET: tutorial
