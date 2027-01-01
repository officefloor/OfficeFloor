package net.officefloor.tutorial.backgroundhttpserver;

import net.officefloor.web.ObjectResponse;

/**
 * Responds with the last clean up.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithCleanUp {

	public void respond(CleanUpSchedule schedule, ObjectResponse<String> response) {
		CleanUp last = schedule.getLast();
		response.send(last == null ? "Not yet run" : "Deleted " + last.deleted() + " at " + last.time());
	}
}
// END SNIPPET: tutorial
