/*-
 * #%L
 * OfficeFrame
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

package net.officefloor.frame.impl.execute.executive;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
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

import net.officefloor.frame.api.executive.Executive;
import net.officefloor.frame.api.manage.Office;
import net.officefloor.frame.impl.execute.officefloor.OfficeFloorImpl;
import net.officefloor.frame.internal.structure.AssetManager;
import net.officefloor.frame.internal.structure.AssetManagerReference;
import net.officefloor.frame.internal.structure.OfficeManager;

/**
 * Ensures the {@link DefaultExecutive} continues when what it runs fails.
 * 
 * @author Daniel Sagenschneider
 */
public class DefaultExecutiveFailureTest {

	/**
	 * {@link DefaultExecutive} to test.
	 */
	private final DefaultExecutive executive = new DefaultExecutive();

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
				DefaultExecutiveFailureTest.this.loggedFailure.compareAndSet(null, record.getThrown());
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

	@BeforeEach
	public void captureLog() {
		Logger logger = OfficeFloorImpl.getFrameworkLogger();
		this.isUseParentHandlers = logger.getUseParentHandlers();
		logger.setUseParentHandlers(false);
		logger.addHandler(this.logHandler);
	}

	@AfterEach
	public void stop() throws Exception {
		try {
			this.executive.stopManaging();
		} finally {
			Logger logger = OfficeFloorImpl.getFrameworkLogger();
			logger.removeHandler(this.logHandler);
			logger.setUseParentHandlers(this.isUseParentHandlers);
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
		this.executive.startManaging(() -> new OfficeManager[] { officeManager });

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
		this.doLogFailureOfScheduledRunnableTest((runnable) -> ((Executive) this.executive).schedule(null, 1, runnable));
	}

	/**
	 * Ensure logs the failure of {@link Runnable} scheduled in the background.
	 */
	@Test
	public void logFailureOfBackgroundScheduledRunnable() throws Exception {
		this.doLogFailureOfScheduledRunnableTest((runnable) -> this.executive.schedule(1, runnable));
	}

	/**
	 * Schedules the {@link Runnable}.
	 */
	@FunctionalInterface
	private static interface Scheduler {
		void schedule(Runnable runnable);
	}

	/**
	 * Undertakes test to ensure failure of scheduled {@link Runnable} is logged.
	 * 
	 * @param scheduler {@link Scheduler}.
	 */
	private void doLogFailureOfScheduledRunnableTest(Scheduler scheduler) throws Exception {

		// Start (no offices to monitor)
		this.executive.startManaging(() -> new OfficeManager[0]);

		// Schedule failing runnable, followed by runnable indicating complete
		final Error failure = new Error("TEST");
		final CountDownLatch isComplete = new CountDownLatch(1);
		scheduler.schedule(() -> {
			throw failure;
		});
		scheduler.schedule(() -> isComplete.countDown());

		// Failure should be logged
		assertTrue(isComplete.await(5, TimeUnit.SECONDS), "Should run the following scheduled runnable");

		// (Each may run on its own thread, so the failure may be logged after)
		final long endTime = System.currentTimeMillis() + 5000;
		while ((this.loggedFailure.get() == null) && (System.currentTimeMillis() < endTime)) {
			Thread.sleep(1);
		}
		assertSame(failure, this.loggedFailure.get(), "Should log the failure of the scheduled runnable");
	}

}
