package net.officefloor.tutorial.backgroundhttpserver;

import net.officefloor.plugin.managedobject.poll.StatePoller;

/**
 * Schedule of the clean up, for dependency injection.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CleanUpSchedule {

	private final StatePoller<CleanUp, ?> poller;

	public CleanUpSchedule(StatePoller<CleanUp, ?> poller) {
		this.poller = poller;
	}

	public CleanUp getLast() {
		return this.poller.getStateNow(); // null if not yet run
	}

	public void runNow() {
		this.poller.poll();
	}
}
// END SNIPPET: tutorial
