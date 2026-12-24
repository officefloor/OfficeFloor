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

package net.officefloor.frame.impl.execute.managedobject;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.source.ManagedObjectSource;
import net.officefloor.frame.api.managedobject.source.ManagedObjectUser;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.MonitorClock;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * <p>
 * Ensure the {@link ManagedObject} can be provided by another {@link Thread}
 * at the same time the {@link Thread} that invoked the
 * {@link ManagedObjectSource} is determining whether to wait on the
 * {@link ManagedObject}.
 * <p>
 * The {@link Thread} of the {@link ManagedObjectSource} is not controlled.
 * Therefore, it may provide the {@link ManagedObject} at any time after the
 * {@link ManagedObjectSource} is invoked.
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class SourceManagedObjectByAnotherThreadTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure the {@link ManagedObject} is used, when provided by another
	 * {@link Thread} just as the sourcing {@link Thread} starts waiting on it.
	 */
	@Test
	public void provideManagedObjectAsStartsWaiting() throws Throwable {
		this.doTest(null);
	}

	/**
	 * Ensure the failure is escalated, when provided by another {@link Thread} just
	 * as the sourcing {@link Thread} starts waiting on the {@link ManagedObject}.
	 */
	@Test
	public void provideFailureAsStartsWaiting() throws Throwable {
		this.doTest(new Exception("TEST"));
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param sourceFailure Failure to provide. <code>null</code> to provide the
	 *                      {@link ManagedObject}.
	 */
	private void doTest(Exception sourceFailure) throws Throwable {

		// Create the object (sourced later by another thread)
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;
		object.managedObjectBuilder.setTimeout(1000);

		// Provide the managed object by another thread just as starts waiting.
		// (The sourcing thread obtains the time on starting to wait)
		Thread sourcingThread = Thread.currentThread();
		Thread[] providingThread = new Thread[] { null };
		this.construct.getOfficeBuilder().setMonitorClock(new MonitorClock() {
			@Override
			public long currentTimeMillis() {
				if ((Thread.currentThread() == sourcingThread) && (object.managedObjectUser != null)
						&& (providingThread[0] == null)) {

					// Provide the managed object with another thread
					ManagedObjectUser user = object.managedObjectUser;
					providingThread[0] = new Thread(() -> {
						if (sourceFailure != null) {
							user.setFailure(sourceFailure);
						} else {
							user.setManagedObject(object);
						}
					});
					providingThread[0].start();

					// Wait until provided (or is blocked waiting on the sourcing thread)
					while (providingThread[0].getState() == Thread.State.NEW
							|| providingThread[0].getState() == Thread.State.RUNNABLE) {
						Thread.yield();
					}
				}
				return 1000000L;
			}

		});

		// Invoke the function
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.THREAD);
		boolean[] isComplete = new boolean[] { false };
		Throwable[] failure = new Throwable[] { null };
		this.construct.triggerFunction("task", null, (escalation) -> {
			synchronized (isComplete) {
				failure[0] = escalation;
				isComplete[0] = true;
				isComplete.notifyAll();
			}
		});

		// Ensure the managed object was provided by another thread
		assertNotNull(providingThread[0], "Invalid test: should provide managed object with another thread");
		providingThread[0].join(10 * 1000);
		assertFalse(providingThread[0].isAlive(), "Should complete providing the managed object");

		// Function should be undertaken with the managed object
		synchronized (isComplete) {
			long endTime = System.currentTimeMillis() + (10 * 1000);
			while ((!isComplete[0]) && (System.currentTimeMillis() < endTime)) {
				isComplete.wait(100);
			}
		}
		assertTrue(isComplete[0], "Process should complete");
		if (sourceFailure != null) {
			assertSame(sourceFailure, failure[0], "Should escalate the failure");
			assertFalse(work.isTaskInvoked, "Should not invoke function, as no managed object");
		} else {
			assertNull(failure[0], "Should be no failure");
			assertTrue(work.isTaskInvoked, "Should invoke function with managed object");
		}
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

}
