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

package net.officefloor.frame.impl.execute.process;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import net.officefloor.frame.api.escalate.EscalationHandler;
import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.profile.ProfiledManagedFunction;
import net.officefloor.frame.api.profile.ProfiledThreadState;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ProcessState;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensure the {@link ProcessState} completes only once, when failure is handled
 * by the {@link OfficeFloor} {@link EscalationHandler}.
 *
 * @author Daniel Sagenschneider
 */
public class ProcessCompleteOnceOnFailureTest extends AbstractOfficeConstructTestCase {

	/**
	 * Number of times the {@link ProcessState} is completed.
	 */
	private final AtomicInteger processCompleteCount = new AtomicInteger(0);

	/**
	 * Number of times the {@link EscalationHandler} is invoked.
	 */
	private final AtomicInteger handledCount = new AtomicInteger(0);

	/**
	 * Indicates if the {@link ProcessState} was complete on handling the failure.
	 */
	private volatile boolean isProcessCompleteOnHandling = false;

	/**
	 * Indicates if the {@link ProcessState} {@link ManagedObject} was cleaned up on
	 * handling the failure.
	 */
	private volatile boolean isObjectRecycledOnHandling = false;

	/**
	 * Ensure completes once, on failure of the main {@link ThreadState}.
	 */
	public void testMainThreadStateFailure() throws Exception {

		// Construct the process bound managed object
		TestObject object = new TestObject("MO", this);
		object.isRecycleFunction = true;

		// Construct the function
		TestWork work = new TestWork();
		this.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.PROCESS);
		this.setupMonitoring(object);

		// Undertake the function
		this.triggerFunction("task", null, null);

		// Ensure the failure is handled before the process is complete
		assertEquals("Should handle the failure", 1, this.handledCount.get());
		assertFalse("Process should not be complete on handling failure", this.isProcessCompleteOnHandling);
		assertFalse("Process managed object should not be cleaned up on handling failure",
				this.isObjectRecycledOnHandling);

		// Ensure the process is completed only the once
		assertEquals("Process should complete only once", 1, this.processCompleteCount.get());
		assertSame("Process managed object should be cleaned up", object, object.recycledManagedObject);
	}

	/**
	 * Ensure completes once, on failure of a spawned {@link ThreadState}.
	 */
	public void testSpawnedThreadStateFailure() throws Exception {

		// Construct the process bound managed object
		TestObject object = new TestObject("MO", this);
		object.isRecycleFunction = true;

		// Construct the functions
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder trigger = this.constructFunction(work, "trigger");
		trigger.buildObject("MO", ManagedObjectScope.PROCESS);
		trigger.buildFlow("spawn", null, true);
		this.constructFunction(work, "spawn");
		this.setupMonitoring(object);

		// Undertake the function (process only completes once spawned thread completes)
		AtomicInteger callbackCount = new AtomicInteger(0);
		FlowCallback callback = (escalation) -> callbackCount.incrementAndGet();
		this.triggerFunction("trigger", null, callback);
		assertEquals("Process should not yet be complete", 0, callbackCount.get());

		// Allow the spawned thread to fail
		work.latch.countDown();
		this.waitForTrue(() -> this.processCompleteCount.get() > 0);

		// Allow time for possible further completion
		Thread.sleep(100);

		// Ensure the failure is handled before the process is complete
		assertEquals("Should handle the failure", 1, this.handledCount.get());
		assertFalse("Process should not be complete on handling failure", this.isProcessCompleteOnHandling);
		assertFalse("Process managed object should not be cleaned up on handling failure",
				this.isObjectRecycledOnHandling);

		// Ensure the process is completed only the once
		assertEquals("Process should complete only once", 1, this.processCompleteCount.get());
		assertEquals("Process callback should be invoked only once", 1, callbackCount.get());
		assertSame("Process managed object should be cleaned up", object, object.recycledManagedObject);
	}

	/**
	 * Sets up the monitoring.
	 * 
	 * @param object {@link ProcessState} bound {@link TestObject}.
	 */
	private void setupMonitoring(TestObject object) {

		// Count the process completions
		// (not including the process that cleans up the managed object)
		this.getOfficeBuilder().setProfiler((profiledProcess) -> {
			for (ProfiledThreadState thread : profiledProcess.getProfiledThreadStates()) {
				for (ProfiledManagedFunction function : thread.getProfiledManagedFunctions()) {
					switch (function.getFunctionName()) {
					case "task":
					case "trigger":
						this.processCompleteCount.incrementAndGet();
						return;
					}
				}
			}
		});

		// Capture state on handling the failure
		this.getOfficeFloorBuilder().setEscalationHandler((escalation) -> {
			this.handledCount.incrementAndGet();
			this.isProcessCompleteOnHandling = (this.processCompleteCount.get() > 0);
			this.isObjectRecycledOnHandling = (object.recycledManagedObject != null);
		});
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final CountDownLatch latch = new CountDownLatch(1);

		public void task(TestObject object) throws Exception {
			throw new Exception("TEST");
		}

		public void trigger(TestObject object, ReflectiveFlow flow) {
			flow.doFlow(null, null);
		}

		public void spawn() throws Exception {
			this.latch.await();
			throw new Exception("TEST");
		}
	}

}
