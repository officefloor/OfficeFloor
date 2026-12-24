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

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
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
