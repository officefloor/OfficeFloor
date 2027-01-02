package net.officefloor.tutorial.backgroundhttpserver;

import java.util.concurrent.TimeUnit;

import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.clock.Clock;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.source.ManagedObjectExecuteContext;
import net.officefloor.frame.api.managedobject.source.impl.AbstractManagedObjectSource;
import net.officefloor.plugin.managedobject.poll.StatePollContext;
import net.officefloor.plugin.managedobject.poll.StatePoller;

/**
 * Starts the clean up with the application, and then at each interval.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CleanUpManagedObjectSource
		extends AbstractManagedObjectSource<None, CleanUpManagedObjectSource.Flows> {

	public enum Flows {
		CLEAN_UP
	}

	private Clock<Long> clock;

	private StatePoller<CleanUp, Flows> poller;

	@Override
	protected void loadSpecification(SpecificationContext context) {
		// No configuration required
	}

	@Override
	protected void loadMetaData(MetaDataContext<None, Flows> context) throws Exception {
		this.clock = context.getManagedObjectSourceContext().getClock((time) -> time);
		context.setObjectClass(CleanUpSchedule.class);
		context.addFlow(Flows.CLEAN_UP, StatePollContext.class);
	}

	@Override
	public void start(ManagedObjectExecuteContext<Flows> context) throws Exception {
		this.poller = StatePoller
				.builder(CleanUp.class, this.clock, Flows.CLEAN_UP, context, (poll) -> this.getManagedObject())
				.parameter((poll) -> poll).identifier("voucher clean up").defaultPollInterval(1, TimeUnit.HOURS)
				.build();
	}

	@Override
	protected ManagedObject getManagedObject() {
		return () -> new CleanUpSchedule(this.poller);
	}
}
// END SNIPPET: tutorial
