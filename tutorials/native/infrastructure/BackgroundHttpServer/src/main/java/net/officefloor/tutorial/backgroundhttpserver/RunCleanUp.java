package net.officefloor.tutorial.backgroundhttpserver;

import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Runs the clean up now.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RunCleanUp {

	public void run(CleanUpSchedule schedule, @HttpResponse(status = 202) ObjectResponse<String> response) {
		schedule.runNow();
		response.send("Started");
	}
}
// END SNIPPET: tutorial
