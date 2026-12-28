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

package net.officefloor.frame.impl.execute.managedobject.asynchronous;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.escalate.ManagedObjectOperationTimedOutEscalation;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.managedobject.AsynchronousManagedObject;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.Closure;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.OfficeManagerTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures the {@link Governance} is disregarded and the {@link ManagedObject}
 * cleaned up, when an asynchronous operation of the
 * {@link AsynchronousManagedObject} times out.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class _timeout_GovernedAsynchronousManagedObjectTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	private final OfficeManagerTestSupport officeManager = new OfficeManagerTestSupport();

	/**
	 * Ensure {@link Governance} disregarded when the time out is found by the
	 * monitoring.
	 */
	@Test
	public void timeOutFoundByMonitoring() throws Exception {
		this.doTest(true);
	}

	/**
	 * Ensure {@link Governance} disregarded when the time out is found by a
	 * {@link ManagedFunction} loading the {@link ManagedObject}.
	 */
	@Test
	public void timeOutFoundByLoadingManagedObject() throws Exception {
		this.doTest(false);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isFoundByMonitoring <code>true</code> for the monitoring to find the
	 *                            time out. <code>false</code> for the time out to
	 *                            be found on loading the {@link ManagedObject}.
	 */
	private void doTest(boolean isFoundByMonitoring) throws Exception {

		// Construct the managed object
		TestObject object = new TestObject("MO", this.construct);
		object.isAsynchronousManagedObject = true;
		object.isRecycleFunction = true;
		object.managedObjectBuilder.setTimeout(10);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct functions (all within the governance)
		TestWork work = new TestWork(isFoundByMonitoring);
		ReflectiveFunctionBuilder task = this.construct.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");
		task.setNextFunction("next");
		ReflectiveFunctionBuilder next = this.construct.constructFunction(work, "next");
		next.getBuilder().addGovernance("GOVERNANCE");
		next.setNextFunction("await");
		ReflectiveFunctionBuilder await = this.construct.constructFunction(work, "await");
		await.buildObject("MO");
		await.getBuilder().addGovernance("GOVERNANCE");

		// Provide governance
		TestGovernance govern = new TestGovernance();
		ReflectiveGovernanceBuilder governance = this.construct.constructGovernance(govern, "GOVERNANCE");
		governance.enforce("enforce");
		governance.disregard("disregard");

		// Trigger function
		Closure<Boolean> isComplete = new Closure<>(false);
		Closure<Throwable> failure = new Closure<>();
		this.construct.triggerFunction("task", null, (escalation) -> {
			isComplete.value = true;
			failure.value = escalation;
		});
		assertTrue(work.isNextInvoked, "Next should be invoked, as not dependent on managed object");

		// Time out by monitoring
		if (isFoundByMonitoring) {
			assertFalse(isComplete.value, "Should be waiting on asynchronous operation");
			this.construct.adjustCurrentTimeMillis(100);
			this.officeManager.getOfficeManager(0).runAssetChecks();
		}

		// Should time out the asynchronous operation
		assertFalse(work.isAwaitInvoked, "Await should not be invoked due to time out");
		assertTrue(isComplete.value, "Process should be complete");
		assertTrue(failure.value instanceof ManagedObjectOperationTimedOutEscalation,
				"Should be time out failure (but was " + failure.value + ")");

		// Ensure governance is disregarded and managed object cleaned up
		assertEquals(0, govern.enforceCount, "Should not enforce governance");
		assertEquals(1, govern.disregardCount, "Should disregard governance");
		assertSame(object, object.recycledManagedObject, "Managed object should be cleaned up");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final boolean isFoundByMonitoring;

		private boolean isNextInvoked = false;

		private boolean isAwaitInvoked = false;

		private TestWork(boolean isFoundByMonitoring) {
			this.isFoundByMonitoring = isFoundByMonitoring;
		}

		public void task(TestObject object) {
			object.asynchronousContext.start(null);
		}

		public void next() {
			this.isNextInvoked = true;
			if (!this.isFoundByMonitoring) {
				// Time passes, so loading the managed object finds the time out
				_timeout_GovernedAsynchronousManagedObjectTest.this.construct.adjustCurrentTimeMillis(100);
			}
		}

		public void await(TestObject object) {
			this.isAwaitInvoked = true;
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private int enforceCount = 0;

		private int disregardCount = 0;

		public void enforce(TestObject[] extensions) {
			this.enforceCount++;
		}

		public void disregard(TestObject[] extensions) {
			this.disregardCount++;
		}
	}

}
