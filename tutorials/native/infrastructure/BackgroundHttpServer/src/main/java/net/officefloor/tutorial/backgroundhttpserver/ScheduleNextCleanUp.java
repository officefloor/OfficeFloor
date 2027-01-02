package net.officefloor.tutorial.backgroundhttpserver;

import java.util.concurrent.TimeUnit;

import net.officefloor.plugin.clazz.Property;
import net.officefloor.plugin.managedobject.poll.StatePollContext;
import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.plugin.variable.Val;

/**
 * Schedules the next clean up.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ScheduleNextCleanUp {

	public void schedule(@Parameter StatePollContext<CleanUp> poll, @Val CleanUp cleanUp,
			@Property("interval.milliseconds") String interval) {
		poll.setNextState(cleanUp, Long.parseLong(interval), TimeUnit.MILLISECONDS);
	}
}
// END SNIPPET: tutorial
