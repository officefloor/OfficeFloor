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

import java.util.LinkedList;
import java.util.List;
import java.util.function.Function;

import net.officefloor.frame.api.clock.Clock;
import net.officefloor.frame.api.clock.ClockFactory;
import net.officefloor.frame.api.executive.BackgroundScheduler;
import net.officefloor.frame.internal.structure.BackgroundScheduling;

/**
 * {@link ClockFactory} implementation.
 * 
 * @author Daniel Sagenschneider
 */
public class ClockFactoryImpl implements ClockFactory, BackgroundScheduling {

	/**
	 * {@link Clock} instances. Guarded by this {@link ClockFactoryImpl}, as
	 * {@link Clock} instances may be created by any {@link Thread} at any time.
	 */
	private final List<ClockImpl<?>> clocks = new LinkedList<>();

	/**
	 * Active {@link Scheduling}. <code>null</code> if no background scheduling.
	 */
	private volatile Scheduling scheduling = null;

	/**
	 * Obtains the current time in seconds since Epoch.
	 * 
	 * @return Current time in seconds since Epoch.
	 */
	protected long currentTimeSeconds() {
		return System.currentTimeMillis() / 1000;
	}

	/*
	 * ================= ClockFactory ======================
	 */

	@Override
	public synchronized <T> Clock<T> createClock(Function<Long, T> translator) {
		ClockImpl<T> clock = new ClockImpl<>(translator);
		this.clocks.add(clock);

		// Created after starting, so start its updates of time
		Scheduling scheduling = this.scheduling;
		if (scheduling != null) {
			scheduling.startUpdates(clock);
		}

		return clock;
	}

	/*
	 * ================== BackgroundScheduling =======================
	 */

	@Override
	public synchronized void startBackgroundScheduling(BackgroundScheduler scheduler) {

		// Start the scheduling (ending any previous scheduling)
		Scheduling scheduling = new Scheduling(scheduler);
		this.scheduling = scheduling;

		// Undertake time updates
		for (ClockImpl<?> clock : this.clocks) {
			scheduling.startUpdates(clock);
		}
	}

	@Override
	public synchronized void stopBackgroundScheduling() {

		// Stop the scheduling (updates yet to run do nothing)
		this.scheduling = null;

		// No further updates, so time is no longer kept
		for (ClockImpl<?> clock : this.clocks) {
			clock.time = null;
		}
	}

	/**
	 * Scheduling of the updates of time, from start to stop of the
	 * {@link BackgroundScheduling}.
	 */
	private class Scheduling {

		/**
		 * {@link BackgroundScheduler}.
		 */
		private final BackgroundScheduler scheduler;

		/**
		 * Instantiate.
		 * 
		 * @param scheduler {@link BackgroundScheduler}.
		 */
		private Scheduling(BackgroundScheduler scheduler) {
			this.scheduler = scheduler;
		}

		/**
		 * Starts the updates of time for the {@link ClockImpl}.
		 * 
		 * @param clock {@link ClockImpl}.
		 */
		private void startUpdates(ClockImpl<?> clock) {

			// Set time immediately.
			// (This also schedules the clock for its further updates to time)
			new ClockUpdate(clock).run();
		}

		/**
		 * Update of time for a {@link ClockImpl}.
		 */
		private class ClockUpdate implements Runnable {

			/**
			 * {@link ClockImpl}.
			 */
			private final ClockImpl<?> clock;

			/**
			 * Instantiate.
			 * 
			 * @param clock {@link ClockImpl}.
			 */
			private ClockUpdate(ClockImpl<?> clock) {
				this.clock = clock;
			}

			/*
			 * ================== Runnable ======================
			 */

			@Override
			public void run() {

				// Do nothing if this scheduling is stopped
				if (ClockFactoryImpl.this.scheduling != Scheduling.this) {
					return;
				}

				// Register for another time update.
				// (Before updating the time, so continues to update the time)
				try {
					Scheduling.this.scheduler.schedule(1000, this);
				} catch (Throwable ex) {
					// No further updates, so not keep time
					this.clock.time = null;
					throw ex;
				}

				// Update the time
				this.clock.updateTime();

				// Not keep time if stopped while updating
				if (ClockFactoryImpl.this.scheduling != Scheduling.this) {
					this.clock.time = null;
				}
			}
		}
	}

	/**
	 * {@link Clock} implementation.
	 */
	private class ClockImpl<T> implements Clock<T> {

		/**
		 * Translator for time.
		 */
		private final Function<Long, T> translator;

		/**
		 * Time. Will be <code>null</code> if no background scheduling.
		 */
		private volatile T time = null;

		/**
		 * Instantiate.
		 * 
		 * @param translator Translator for time.
		 */
		private ClockImpl(Function<Long, T> translator) {
			this.translator = translator;
		}

		/**
		 * Updates the time.
		 */
		private void updateTime() {
			try {
				this.time = this.translator.apply(ClockFactoryImpl.this.currentTimeSeconds());
			} catch (Throwable ex) {
				// Not keep previous time. Failure is provided on obtaining the time.
				this.time = null;
			}
		}

		/*
		 * =================== Time =========================
		 */

		@Override
		public T getTime() {
			T time = this.time;
			return time != null ? time : this.translator.apply(ClockFactoryImpl.this.currentTimeSeconds());
		}
	}

}
