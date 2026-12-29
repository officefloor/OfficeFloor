/*-
 * #%L
 * Web Executive
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

package net.officefloor.web.executive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.BitSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.escalate.SourceManagedObjectTimedOutEscalation;
import net.officefloor.frame.api.executive.Executive;
import net.officefloor.frame.api.executive.source.ExecutiveSourceContext;
import net.officefloor.frame.api.manage.Office;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.impl.execute.officefloor.OfficeFloorImpl;
import net.officefloor.frame.internal.structure.AssetManager;
import net.officefloor.frame.internal.structure.AssetManagerReference;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.OfficeManager;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;
import net.openhft.affinity.Affinity;

/**
 * Ensures the {@link WebThreadAffinityExecutive} monitors the {@link Office}
 * instances and continues when what it runs fails.
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class WebThreadAffinityExecutiveMonitorTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Logged failure.
	 */
	private final AtomicReference<Throwable> loggedFailure = new AtomicReference<>();

	/**
	 * Captures the logged failure.
	 */
	private final Handler logHandler = new Handler() {

		@Override
		public void publish(LogRecord record) {
			if ((record.getLevel() == Level.SEVERE) && (record.getThrown() != null)) {
				WebThreadAffinityExecutiveMonitorTest.this.loggedFailure.compareAndSet(null, record.getThrown());
			}
		}

		@Override
		public void flush() {
		}

		@Override
		public void close() {
		}
	};

	/**
	 * Indicates whether the {@link Logger} used its parent {@link Handler}
	 * instances.
	 */
	private boolean isUseParentHandlers;

	/**
	 * Initial {@link Affinity} to reset.
	 */
	private BitSet initialAffinity;

	/**
	 * {@link WebThreadAffinityExecutive} used directly.
	 */
	private WebThreadAffinityExecutive executive = null;

	@BeforeEach
	public void setup() {

		// Capture initial affinity (to allow reset)
		this.initialAffinity = Affinity.getAffinity();

		// Capture the log
		Logger logger = OfficeFloorImpl.getFrameworkLogger();
		this.isUseParentHandlers = logger.getUseParentHandlers();
		logger.setUseParentHandlers(false);
		logger.addHandler(this.logHandler);
	}

	@AfterEach
	public void reset() throws Exception {
		try {
			if (this.executive != null) {
				this.executive.stopManaging();
			}
		} finally {
			Logger logger = OfficeFloorImpl.getFrameworkLogger();
			logger.removeHandler(this.logHandler);
			logger.setUseParentHandlers(this.isUseParentHandlers);
			Affinity.setAffinity(this.initialAffinity);
		}
	}

	/**
	 * Ensure the {@link Office} is monitored, so that the time out in sourcing a
	 * {@link ManagedObject} is found.
	 */
	@Test
	public void timeOutSourcingManagedObject() throws Exception {

		// Use the executive, monitoring the office
		this.construct.getOfficeFloorBuilder().setExecutive(WebThreadAffinityExecutiveSource.class);
		this.construct.getOfficeBuilder().setMonitorOfficeInterval(10);

		// Create the object that never completes being sourced
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;
		object.managedObjectBuilder.setTimeout(10);

		// Create the function
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.THREAD);

		// Invoke the function
		CountDownLatch isComplete = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		this.construct.triggerFunction("task", null, (escalation) -> {
			failure.set(escalation);
			isComplete.countDown();
		});

		// Time out sourcing the managed object (found only by monitoring the office)
		this.construct.adjustCurrentTimeMillis(100);
		assertTrue(isComplete.await(5, TimeUnit.SECONDS),
				"Monitoring the office should time out sourcing the managed object");
		assertFalse(work.isTaskInvoked, "Task should not be invoked");
		assertTrue(failure.get() instanceof SourceManagedObjectTimedOutEscalation,
				"Should propagate time out failure, but was " + failure.get());
		SourceManagedObjectTimedOutEscalation timeout = (SourceManagedObjectTimedOutEscalation) failure.get();
		assertEquals(TestObject.class, timeout.getObjectType(), "Incorrect object timed out");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		public volatile boolean isTaskInvoked = false;

		public void task(TestObject object) {
			this.isTaskInvoked = true;
		}
	}

	/**
	 * Ensure continues to monitor the {@link Office} after a failure in
	 * monitoring.
	 */
	@Test
	public void continueMonitoringOfficeAfterFailure() throws Exception {

		// Office manager failing on first monitoring
		final Error failure = new Error("TEST");
		final AtomicInteger checkCount = new AtomicInteger(0);
		final CountDownLatch furtherChecks = new CountDownLatch(3);
		OfficeManager officeManager = new OfficeManager() {

			@Override
			public AssetManager getAssetManager(AssetManagerReference assetManagerReference) {
				throw new IllegalStateException("Should not require " + AssetManager.class.getSimpleName());
			}

			@Override
			public long getMonitorInterval() {
				return 1;
			}

			@Override
			public void runAssetChecks() {
				if (checkCount.incrementAndGet() == 1) {
					throw failure;
				}
				furtherChecks.countDown();
			}
		};

		// Start monitoring the office
		this.createExecutive().startManaging(() -> new OfficeManager[] { officeManager });

		// Should continue monitoring after the failure
		assertTrue(furtherChecks.await(5, TimeUnit.SECONDS),
				"Should continue monitoring after failure (checks undertaken: " + checkCount.get() + ")");
		assertSame(failure, this.loggedFailure.get(), "Should log the monitoring failure");
	}

	/**
	 * Ensure logs the failure of {@link Runnable} scheduled for a process.
	 */
	@Test
	public void logFailureOfProcessScheduledRunnable() throws Exception {
		this.doLogFailureOfScheduledRunnableTest((executive, runnable) -> executive
				.schedule(executive.createProcessIdentifier(null), 1, runnable));
	}

	/**
	 * Ensure logs the failure of {@link Runnable} scheduled in the background.
	 */
	@Test
	public void logFailureOfBackgroundScheduledRunnable() throws Exception {
		this.doLogFailureOfScheduledRunnableTest((executive, runnable) -> executive.schedule(1, runnable));
	}

	/**
	 * Schedules the {@link Runnable}.
	 */
	@FunctionalInterface
	private static interface Scheduler {
		void schedule(WebThreadAffinityExecutive executive, Runnable runnable);
	}

	/**
	 * Undertakes test to ensure failure of scheduled {@link Runnable} is logged.
	 *
	 * @param scheduler {@link Scheduler}.
	 */
	private void doLogFailureOfScheduledRunnableTest(Scheduler scheduler) throws Exception {

		// Start (no offices to monitor)
		WebThreadAffinityExecutive executive = this.createExecutive();
		executive.startManaging(() -> new OfficeManager[0]);

		// Schedule failing runnable, followed by runnable indicating complete
		final Error failure = new Error("TEST");
		final CountDownLatch isComplete = new CountDownLatch(1);
		scheduler.schedule(executive, () -> {
			throw failure;
		});
		scheduler.schedule(executive, () -> isComplete.countDown());

		// Failure should be logged
		assertTrue(isComplete.await(5, TimeUnit.SECONDS), "Should run the following scheduled runnable");
		assertSame(failure, this.loggedFailure.get(), "Should log the failure of the scheduled runnable");
	}

	/**
	 * Ensure stops without failure when a {@link Runnable} keeps scheduling itself
	 * in the background (as each clock does).
	 */
	@Test
	public void stopWithRunnableSchedulingItselfInBackground() throws Exception {

		// Start (no offices to monitor)
		WebThreadAffinityExecutive executive = this.createExecutive();
		executive.startManaging(() -> new OfficeManager[0]);

		// Keep scheduling in the background
		final CountDownLatch isRunning = new CountDownLatch(2);
		Runnable repeating = new Runnable() {
			@Override
			public void run() {
				isRunning.countDown();
				executive.schedule(200, this);
			}
		};
		executive.schedule(1, repeating);
		assertTrue(isRunning.await(5, TimeUnit.SECONDS), "Should be running in the background");

		// Stop (should not run again, to then fail on being unable to schedule)
		this.executive = null;
		executive.stopManaging();
		Thread.sleep(400);
		assertEquals(null, this.loggedFailure.get(), "Should be no failure on stopping");
	}

	/**
	 * Ensure stops without failure when a {@link Runnable} is running as it stops,
	 * to then schedule itself again.
	 */
	@Test
	public void stopWhileRunnableIsRunningInBackground() throws Exception {

		// Start (no offices to monitor)
		WebThreadAffinityExecutive executive = this.createExecutive();
		executive.startManaging(() -> new OfficeManager[0]);

		// Run until stopping, to only then schedule again
		final CountDownLatch isRunning = new CountDownLatch(1);
		final CountDownLatch isScheduled = new CountDownLatch(1);
		executive.schedule(1, () -> {
			isRunning.countDown();
			try {
				Thread.sleep(10_000);
			} catch (InterruptedException ex) {
				// Stopping
			}
			executive.schedule(1, () -> {
			});
			isScheduled.countDown();
		});
		assertTrue(isRunning.await(5, TimeUnit.SECONDS), "Should be running in the background");

		// Stop
		this.executive = null;
		executive.stopManaging();
		assertEquals(null, this.loggedFailure.get(), "Should be no failure on stopping");
		assertTrue(isScheduled.await(5, TimeUnit.SECONDS), "Should have scheduled without failure");
	}

	/**
	 * Creates the {@link WebThreadAffinityExecutive} to use directly.
	 *
	 * @return {@link WebThreadAffinityExecutive}.
	 */
	private WebThreadAffinityExecutive createExecutive() throws Exception {
		ExecutiveSourceContext context = (ExecutiveSourceContext) Proxy.newProxyInstance(
				this.getClass().getClassLoader(), new Class[] { ExecutiveSourceContext.class },
				(proxy, method, args) -> {
					assertEquals("createThreadFactory", method.getName(), "Should only create thread factories");
					Executive executive = (Executive) args[1];
					ThreadFactory threadFactory = (runnable) -> executive.createThread("TEST", null, runnable);
					return threadFactory;
				});
		this.executive = new WebThreadAffinityExecutive(CpuCore.getCores(), context);
		return this.executive;
	}

}
