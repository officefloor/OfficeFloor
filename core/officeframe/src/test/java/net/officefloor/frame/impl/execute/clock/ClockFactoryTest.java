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

package net.officefloor.frame.impl.execute.clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.api.clock.Clock;
import net.officefloor.frame.api.clock.ClockFactory;

/**
 * Tests the default {@link ClockFactory}.
 * 
 * @author Daniel Sagenschneider
 */
public class ClockFactoryTest {

	/**
	 * Ensure appropriately updates time.
	 */
	@Test
	public void clockFactory() {

		// Create the clock
		MockClockFactory clockFactory = new MockClockFactory();

		// Translators
		Function<Long, ZonedDateTime> dateTimeTranslator = (time) -> Instant.ofEpochSecond(time)
				.atZone(ZoneId.of("UTC"));

		// Create some clocks
		Clock<Long> seconds = clockFactory.createClock((time) -> time);
		Clock<ZonedDateTime> dateTime = clockFactory.createClock(dateTimeTranslator);

		// Assert the time on the clocks
		Consumer<Long> assertTimes = (currentTimeSeconds) -> {

			// Trigger timer to update time
			clockFactory.currentTimeSeconds = currentTimeSeconds;

			// Ensure clock as expected
			assertEquals(Long.valueOf(currentTimeSeconds), seconds.getTime(),
					"Incorrect seconds - " + currentTimeSeconds);
			assertEquals(dateTimeTranslator.apply(currentTimeSeconds), dateTime.getTime(),
					"Incorrect date time - " + currentTimeSeconds);
		};

		// Validate the clock
		assertTimes.accept(1000L);
		assertTimes.accept(Instant.now().getEpochSecond());
	}

	/**
	 * Ensure each {@link Clock} is scheduled only once for its next update of
	 * time.
	 */
	@Test
	public void scheduleEachClockOnlyOnce() {

		// Create the clocks
		MockClockFactory clockFactory = new MockClockFactory();
		clockFactory.currentTimeSeconds = 1000;
		Clock<Long> one = clockFactory.createClock((time) -> time);
		Clock<Long> two = clockFactory.createClock((time) -> time + 1);

		// Start the background scheduling (capturing what is scheduled)
		List<Runnable> scheduled = new LinkedList<>();
		clockFactory.startBackgroundScheduling((delay, runnable) -> {
			assertEquals(1000, delay, "Should update time each second");
			scheduled.add(runnable);
		});
		assertEquals(Long.valueOf(1000), one.getTime(), "Should have time on starting");
		assertEquals(Long.valueOf(1001), two.getTime(), "Should have translated time on starting");
		assertEquals(2, scheduled.size(), "Each clock should be scheduled once on starting");

		// Undertake updates of time (each clock continues to be scheduled only once)
		for (int i = 1; i <= 3; i++) {
			clockFactory.currentTimeSeconds = 1000 + i;
			List<Runnable> updates = new ArrayList<>(scheduled);
			scheduled.clear();
			for (Runnable update : updates) {
				update.run();
			}
			assertEquals(Long.valueOf(1000 + i), one.getTime(), "Should update time");
			assertEquals(Long.valueOf(1001 + i), two.getTime(), "Should update translated time");
			assertEquals(2, scheduled.size(), "Each clock should be scheduled once for update " + i);
		}
	}

	/**
	 * Ensure a failure in translating the time does not stop the further updates
	 * of time, nor the other {@link Clock} instances.
	 */
	@Test
	public void continueUpdatesAfterTranslateFailure() {

		// Create the clocks (first fails translating a particular time)
		MockClockFactory clockFactory = new MockClockFactory();
		clockFactory.currentTimeSeconds = 1001;
		final RuntimeException failure = new RuntimeException("TEST");
		Clock<Long> failing = clockFactory.createClock((time) -> {
			if (time == 1001) {
				throw failure;
			}
			return time;
		});
		Clock<Long> other = clockFactory.createClock((time) -> time);

		// Start with the failure (other clock is still started)
		List<Runnable> scheduled = new LinkedList<>();
		clockFactory.startBackgroundScheduling((delay, runnable) -> scheduled.add(runnable));
		assertEquals(Long.valueOf(1001), other.getTime(), "Other clock should have time on starting");
		assertEquals(2, scheduled.size(), "Both clocks should be scheduled on starting");

		// Failure is provided to the user of the clock
		assertSame(failure, assertThrows(RuntimeException.class, () -> failing.getTime()),
				"Should have failure on starting");

		// Update to time that translates
		clockFactory.currentTimeSeconds = 1000;
		runScheduled(scheduled);
		assertEquals(Long.valueOf(1000), failing.getTime(), "Should update time");
		assertEquals(2, scheduled.size(), "Both clocks should be scheduled for following update");

		// Update with failure (not keeping the previous time)
		clockFactory.currentTimeSeconds = 1001;
		runScheduled(scheduled);
		assertSame(failure, assertThrows(RuntimeException.class, () -> failing.getTime()),
				"Should have failure and not the previous time");
		assertEquals(Long.valueOf(1001), other.getTime(), "Other clock should be updated");
		assertEquals(2, scheduled.size(), "Both clocks should still be scheduled after failure");

		// Continues to update after the failure
		clockFactory.currentTimeSeconds = 1002;
		runScheduled(scheduled);
		assertEquals(Long.valueOf(1002), failing.getTime(), "Should update time after failure");
		assertEquals(2, scheduled.size(), "Both clocks should continue to be scheduled");
	}

	/**
	 * Ensure the time is not kept once the background scheduling is stopped.
	 */
	@Test
	public void notKeepTimeOnceStopped() {

		// Create the clock and start
		MockClockFactory clockFactory = new MockClockFactory();
		clockFactory.currentTimeSeconds = 1000;
		Clock<Long> clock = clockFactory.createClock((time) -> time);
		List<Runnable> scheduled = new LinkedList<>();
		clockFactory.startBackgroundScheduling((delay, runnable) -> scheduled.add(runnable));
		assertEquals(Long.valueOf(1000), clock.getTime(), "Should have time on starting");

		// Stop (time now always the current time)
		clockFactory.stopBackgroundScheduling();
		clockFactory.currentTimeSeconds = 2000;
		assertEquals(Long.valueOf(2000), clock.getTime(), "Should not keep time once stopped");

		// Update yet to run does nothing once stopped
		runScheduled(scheduled);
		assertEquals(0, scheduled.size(), "Should not schedule once stopped");
		clockFactory.currentTimeSeconds = 3000;
		assertEquals(Long.valueOf(3000), clock.getTime(), "Update after stop should not keep time");

		// Start again (as OfficeFloor may be opened again)
		clockFactory.startBackgroundScheduling((delay, runnable) -> scheduled.add(runnable));
		assertEquals(1, scheduled.size(), "Should be scheduled on starting again");
		clockFactory.currentTimeSeconds = 4000;
		assertEquals(Long.valueOf(3000), clock.getTime(), "Should keep time between updates once started again");
		runScheduled(scheduled);
		assertEquals(Long.valueOf(4000), clock.getTime(), "Should update time once started again");
		assertEquals(1, scheduled.size(), "Should be scheduled once for following update");
	}

	/**
	 * Ensure a {@link Clock} created after starting is also updated in the
	 * background.
	 */
	@Test
	public void scheduleClockCreatedAfterStarting() {

		// Start
		MockClockFactory clockFactory = new MockClockFactory();
		clockFactory.currentTimeSeconds = 1000;
		List<Runnable> scheduled = new LinkedList<>();
		clockFactory.startBackgroundScheduling((delay, runnable) -> scheduled.add(runnable));
		assertEquals(0, scheduled.size(), "No clocks to schedule");

		// Create clock after starting
		Clock<Long> clock = clockFactory.createClock((time) -> time);
		assertEquals(1, scheduled.size(), "Clock should be scheduled on being created");

		// Time is kept between the updates
		clockFactory.currentTimeSeconds = 1001;
		assertEquals(Long.valueOf(1000), clock.getTime(), "Should keep time between updates");
		runScheduled(scheduled);
		assertEquals(Long.valueOf(1001), clock.getTime(), "Should update time");
		assertEquals(1, scheduled.size(), "Should be scheduled once for following update");
	}

	/**
	 * Ensure each {@link Clock} is scheduled once when the {@link Clock}
	 * instances are created by another {@link Thread} while starting.
	 */
	@Test
	public void createClocksWhileStarting() throws Exception {
		final int CLOCK_COUNT = 1000;
		for (int repeat = 0; repeat < 50; repeat++) {

			// Create clocks on another thread
			MockClockFactory clockFactory = new MockClockFactory();
			clockFactory.currentTimeSeconds = 1000;
			for (int i = 0; i < 10; i++) {
				clockFactory.createClock((time) -> time);
			}
			AtomicReference<Throwable> createFailure = new AtomicReference<>();
			Thread creator = new Thread(() -> {
				try {
					for (int i = 0; i < CLOCK_COUNT; i++) {
						clockFactory.createClock((time) -> time);
					}
				} catch (Throwable ex) {
					createFailure.set(ex);
				}
			});

			// Start while creating the clocks
			Queue<Runnable> scheduled = new ConcurrentLinkedQueue<>();
			creator.start();
			clockFactory.startBackgroundScheduling((delay, runnable) -> scheduled.add(runnable));
			creator.join();

			// Every clock should be scheduled once
			assertNull(createFailure.get(), "Should be no failure creating clocks");
			assertEquals(CLOCK_COUNT + 10, scheduled.size(), "Each clock should be scheduled once");
			assertEquals(CLOCK_COUNT + 10, new HashSet<>(scheduled).size(), "Each clock should be scheduled");
		}
	}

	/**
	 * Runs the scheduled {@link Runnable} instances.
	 * 
	 * @param scheduled Scheduled {@link Runnable} instances. Loaded with what
	 *                  they then schedule.
	 */
	private static void runScheduled(List<Runnable> scheduled) {
		List<Runnable> updates = new ArrayList<>(scheduled);
		scheduled.clear();
		for (Runnable update : updates) {
			update.run();
		}
	}

	/**
	 * {@link ClockFactory} mock time.
	 */
	private static class MockClockFactory extends ClockFactoryImpl {

		/**
		 * Current time in seconds since Epoch.
		 */
		private long currentTimeSeconds;

		/*
		 * ================ ClockFactory ===================
		 */

		@Override
		protected long currentTimeSeconds() {
			return this.currentTimeSeconds;
		}
	}

}
