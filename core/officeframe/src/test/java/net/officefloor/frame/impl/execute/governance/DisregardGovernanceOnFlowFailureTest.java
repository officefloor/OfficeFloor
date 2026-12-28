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

package net.officefloor.frame.impl.execute.governance;

import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.internal.structure.Flow;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensure disregard {@link Governance} of a failed {@link Flow}, when the
 * {@link FlowCallback} handles the failure.
 *
 * @author Daniel Sagenschneider
 */
public class DisregardGovernanceOnFlowFailureTest extends AbstractOfficeConstructTestCase {

	/**
	 * Ensure the {@link Governance} of the failed {@link Flow} is disregarded (for
	 * example, the transaction rolled back), when the {@link FlowCallback} handles
	 * the failure.
	 */
	public void testDisregardGovernanceOfFailedFlow() throws Exception {
		TestGovernance govern = this.doTest(false, false, new Exception("TEST"));
		assertTrue("Should disregard governance of failed flow", govern.isDisregarded);
		assertFalse("Should not enforce governance of failed flow", govern.isEnforced);
		assertTrue("Should disregard before the callback (so callback is not within the failed governance)",
				govern.isDisregardedBeforeCallback);
	}

	/**
	 * Ensure the same for failed {@link Flow} in spawned {@link ThreadState}.
	 */
	public void testDisregardGovernanceOfFailedSpawnedFlow() throws Exception {
		TestGovernance govern = this.doTest(false, true, new Exception("TEST"));
		assertTrue("Should disregard governance of failed flow", govern.isDisregarded);
		assertFalse("Should not enforce governance of failed flow", govern.isEnforced);
	}

	/**
	 * Ensure the {@link Governance} required by the function handling the failure
	 * is kept, as that function is recovering from the failure within its
	 * {@link Governance}.
	 */
	public void testKeepGovernanceRequiredByFunctionHandlingFailure() throws Exception {
		TestGovernance govern = this.doTest(true, false, new Exception("TEST"));
		assertTrue("Should enforce governance of function handling the failure", govern.isEnforced);
		assertFalse("Should not disregard governance of function handling the failure", govern.isDisregarded);
	}

	/**
	 * Ensure the {@link Governance} of the successful {@link Flow} is enforced.
	 */
	public void testEnforceGovernanceOfSuccessfulFlow() throws Exception {
		TestGovernance govern = this.doTest(false, false, null);
		assertTrue("Should enforce governance of successful flow", govern.isEnforced);
		assertFalse("Should not disregard governance of successful flow", govern.isDisregarded);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isTaskGoverned Whether the function invoking the {@link Flow} also
	 *                       requires the {@link Governance}.
	 * @param isSpawn        Whether to spawn the {@link ThreadState} for the
	 *                       {@link Flow}.
	 * @param failure        Failure of the governed function of the {@link Flow}.
	 *                       <code>null</code> for no failure.
	 * @return {@link TestGovernance}.
	 */
	private TestGovernance doTest(boolean isTaskGoverned, boolean isSpawn, Exception failure) throws Exception {

		// Construct the managed object
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the functions
		TestWork work = new TestWork(failure);
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildFlow("governed", null, isSpawn);
		task.setNextFunction("next");
		if (isTaskGoverned) {
			task.getBuilder().addGovernance("GOVERNANCE");
		}
		ReflectiveFunctionBuilder governed = this.constructFunction(work, "governed");
		governed.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		governed.getBuilder().addGovernance("GOVERNANCE");
		this.constructFunction(work, "next");

		// Provide governance
		TestGovernance govern = new TestGovernance(work);
		ReflectiveGovernanceBuilder governance = this.constructGovernance(govern, "GOVERNANCE");
		governance.enforce("enforce");
		governance.disregard("disregard");

		// Invoke the function
		this.invokeFunction("task", null);

		// Ensure the failure is handled by the callback and continues on
		assertTrue("Callback should be invoked", work.isCallback);
		assertSame("Callback should handle the failure", failure, work.handledFailure);
		assertTrue("Should continue on to next function", work.isNext);

		// Return the governance
		return govern;
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final Exception failure;

		private volatile boolean isCallback = false;

		private volatile Throwable handledFailure = null;

		private volatile boolean isNext = false;

		public TestWork(Exception failure) {
			this.failure = failure;
		}

		public void task(ReflectiveFlow flow) {
			flow.doFlow(null, (escalation) -> {
				this.isCallback = true;
				this.handledFailure = escalation;
			});
		}

		public void governed(TestObject object) throws Exception {
			if (this.failure != null) {
				throw this.failure;
			}
		}

		public void next() {
			this.isNext = true;
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private final TestWork work;

		private volatile boolean isEnforced = false;

		private volatile boolean isDisregarded = false;

		private volatile boolean isDisregardedBeforeCallback = false;

		public TestGovernance(TestWork work) {
			this.work = work;
		}

		public void enforce(TestObject[] extensions) {
			this.isEnforced = true;
		}

		public void disregard(TestObject[] extensions) {
			this.isDisregarded = true;
			this.isDisregardedBeforeCallback = !this.work.isCallback;
		}
	}

}
