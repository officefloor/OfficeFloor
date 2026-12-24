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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.build.OfficeBuilder;
import net.officefloor.frame.api.escalate.SourceManagedObjectTimedOutEscalation;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.Closure;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.OfficeManagerTestSupport;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensure a {@link ManagedObject} with no timeout configured has the default
 * timeout of the office to be sourced (rather than timing out immediately).
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class _timeout_DefaultDelayedSourceManagedObjectTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	private final OfficeManagerTestSupport officeManager = new OfficeManagerTestSupport();

	/**
	 * Ensure not time out before the default timeout.
	 */
	@Test
	public void notTimeOutBeforeDefaultTimeout_ProcessState() throws Exception {
		this.doNotTimeOutTest(ManagedObjectScope.PROCESS);
	}

	/**
	 * Ensure not time out before the default timeout.
	 */
	@Test
	public void notTimeOutBeforeDefaultTimeout_ThreadState() throws Exception {
		this.doNotTimeOutTest(ManagedObjectScope.THREAD);
	}

	/**
	 * Ensure not time out before the default timeout.
	 */
	@Test
	public void notTimeOutBeforeDefaultTimeout_ManagedFunction() throws Exception {
		this.doNotTimeOutTest(ManagedObjectScope.FUNCTION);
	}

	/**
	 * Ensure time out after the default timeout.
	 */
	@Test
	public void timeOutAfterDefaultTimeout() throws Exception {
		this.doTimeOutTest(null, 10 * 1000);
	}

	/**
	 * Ensure time out after the default timeout configured for the office.
	 */
	@Test
	public void timeOutAfterConfiguredDefaultTimeout() throws Exception {
		this.doTimeOutTest(500L, 500);
	}

	/**
	 * Ensures does not time out before the default timeout.
	 * 
	 * @param scope {@link ManagedObjectScope}.
	 */
	private void doNotTimeOutTest(ManagedObjectScope scope) throws Exception {

		// Create the object (with no timeout configured)
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;

		// Invoke the function
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", scope);
		Closure<Boolean> isComplete = new Closure<>(false);
		Closure<Throwable> failure = new Closure<>();
		this.construct.triggerFunction("task", null, (escalation) -> {
			isComplete.value = true;
			failure.value = escalation;
		});
		assertFalse(work.isTaskInvoked, "Should be waiting on managed object");

		// Should still be waiting some time later
		this.construct.adjustCurrentTimeMillis(5);
		this.officeManager.getOfficeManager(0).runAssetChecks();
		assertNull(failure.value, "Should not fail sourcing the managed object");
		assertFalse(isComplete.value, "Should still be waiting on managed object");

		// Source the managed object
		object.managedObjectUser.setManagedObject(object);
		assertTrue(work.isTaskInvoked, "Should invoke task with managed object");
		assertNull(failure.value, "Should be no failure");
		assertTrue(isComplete.value, "Process should be complete");
	}

	/**
	 * Ensures times out after the default timeout.
	 * 
	 * @param configuredDefaultTimeout Default timeout to configure for the office.
	 *                                 <code>null</code> to not configure.
	 * @param expectedTimeout          Expected timeout.
	 */
	private void doTimeOutTest(Long configuredDefaultTimeout, long expectedTimeout) throws Exception {

		// Configure the default timeout
		if (configuredDefaultTimeout != null) {
			OfficeBuilder officeBuilder = this.construct.getOfficeBuilder();
			officeBuilder.setDefaultAsynchronousFlowTimeout(configuredDefaultTimeout);
		}

		// Create the object (with no timeout configured)
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;

		// Invoke the function
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.THREAD);
		Closure<Boolean> isComplete = new Closure<>(false);
		Closure<Throwable> failure = new Closure<>();
		this.construct.triggerFunction("task", null, (escalation) -> {
			isComplete.value = true;
			failure.value = escalation;
		});

		// Should not time out at the default timeout
		this.construct.adjustCurrentTimeMillis(expectedTimeout);
		this.officeManager.getOfficeManager(0).runAssetChecks();
		assertFalse(isComplete.value, "Should not time out at default timeout");

		// Should time out after the default timeout
		this.construct.adjustCurrentTimeMillis(1);
		this.officeManager.getOfficeManager(0).runAssetChecks();
		assertFalse(work.isTaskInvoked, "Task should not be invoked");
		assertTrue(isComplete.value, "Process should now be complete");
		assertTrue(failure.value instanceof SourceManagedObjectTimedOutEscalation, "Should propagate time out failure");
		SourceManagedObjectTimedOutEscalation timeout = (SourceManagedObjectTimedOutEscalation) failure.value;
		assertEquals(TestObject.class, timeout.getObjectType(), "Incorrect object timed out");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		public boolean isTaskInvoked = false;

		public void task(TestObject object) {
			this.isTaskInvoked = true;
		}
	}

}
