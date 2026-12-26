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

package net.officefloor.frame.impl.execute.function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.internal.structure.Flow;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures failure of a {@link ManagedFunction} is not lost when the
 * {@link ManagedFunction} has a {@link Flow} with {@link FlowCallback} that is
 * yet to be undertaken.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class FailWithPendingFlowCallbackTest {

	/**
	 * {@link ConstructTestSupport}.
	 */
	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure failure of the {@link AsynchronousFlow} is the failure of the
	 * {@link ManagedFunction}.
	 */
	@Test
	public void failAsynchronousFlow() throws Exception {
		this.doTest(true, false);
	}

	/**
	 * Ensure failure of the {@link AsynchronousFlow} is the failure of the
	 * {@link ManagedFunction}, with the pending {@link Flow} cancelled.
	 */
	@Test
	public void failAsynchronousFlowWithPendingFlowCallback() throws Exception {
		this.doTest(true, true);
	}

	/**
	 * Ensure failure of the {@link ManagedFunction} is the failure, with the
	 * pending {@link Flow} cancelled.
	 */
	@Test
	public void failFunctionWithPendingFlowCallback() throws Exception {
		this.doTest(false, true);
	}

	/**
	 * Ensure failure of the {@link ThreadState} (here {@link Governance} failing
	 * to be enforced) does not have the {@link FlowCallback} of a waiting
	 * {@link ManagedFunction} undertaken as if the {@link Flow} was successful.
	 */
	@Test
	public void failThreadStateWithPendingFlowCallback() throws Exception {

		// Construct the managed object
		TestObject object = new TestObject("MO", this.construct);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the functions (leaving governed function enforces governance)
		GovernanceWork work = new GovernanceWork();
		ReflectiveFunctionBuilder function = this.construct.constructFunction(work, "function");
		function.buildFlow("governed", null, false);
		function.setNextFunction("next");
		ReflectiveFunctionBuilder governed = this.construct.constructFunction(work, "governed");
		governed.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		governed.getBuilder().addGovernance("GOVERNANCE");
		governed.setNextFunction("ungoverned");
		this.construct.constructFunction(work, "ungoverned");
		this.construct.constructFunction(work, "next");

		// Provide governance that fails to enforce
		ReflectiveGovernanceBuilder governance = this.construct.constructGovernance(work, "GOVERNANCE");
		governance.enforce("enforce");

		// Trigger the function
		boolean[] isComplete = new boolean[] { false };
		Throwable[] escalation = new Throwable[] { null };
		this.construct.triggerFunction("function", null, (failure) -> {
			escalation[0] = failure;
			isComplete[0] = true;
		});

		// Ensure the failure is reported
		assertTrue(isComplete[0], "Process should be complete");
		assertSame(work.failure, escalation[0], "Should report the failure");

		// Ensure function does not continue (as thread state failed)
		assertFalse(work.isUngovernedRun, "Should not undertake function, as governance failed");
		assertEquals(0, work.callbackCount, "Should not undertake callback, as flow did not complete");
		assertFalse(work.isNextRun, "Should not undertake next function, as thread state failed");
	}

	/**
	 * Test functionality for {@link Governance} failure.
	 */
	public class GovernanceWork {

		private final Exception failure = new Exception("TEST");

		private volatile int callbackCount = 0;

		private volatile boolean isUngovernedRun = false;

		private volatile boolean isNextRun = false;

		public void function(ReflectiveFlow flow) {
			flow.doFlow(null, (escalation) -> this.callbackCount++);
		}

		public void governed(TestObject object) {
		}

		public void ungoverned() {
			this.isUngovernedRun = true;
		}

		public void next() {
			this.isNextRun = true;
		}

		public void enforce(TestObject[] extensions) throws Exception {
			throw this.failure;
		}
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isAsynchronousFlowFail Indicates if {@link AsynchronousFlow} fails.
	 *                               Otherwise, the {@link ManagedFunction} fails.
	 * @param isPendingFlow          Indicates if a {@link Flow} with
	 *                               {@link FlowCallback} is pending.
	 */
	private void doTest(boolean isAsynchronousFlowFail, boolean isPendingFlow) throws Exception {

		// Construct the functions
		TestWork work = new TestWork(isAsynchronousFlowFail, isPendingFlow);
		ReflectiveFunctionBuilder function = this.construct.constructFunction(work, "function");
		function.buildFlow("flow", null, false);
		function.buildAsynchronousFlow();
		this.construct.constructFunction(work, "flow");

		// Trigger the function
		boolean[] isComplete = new boolean[] { false };
		Throwable[] escalation = new Throwable[] { null };
		this.construct.triggerFunction("function", null, (failure) -> {
			escalation[0] = failure;
			isComplete[0] = true;
		});

		// Fail the asynchronous flow
		if (isAsynchronousFlowFail) {
			assertFalse(isComplete[0], "Should be waiting on asynchronous flow");
			work.asynchronousFlow.complete(() -> {
				throw work.failure;
			});
		}

		// Ensure the failure is reported
		assertTrue(isComplete[0], "Process should be complete");
		assertSame(work.failure, escalation[0], "Should report the failure");

		// Ensure pending flow is cancelled (neither flow nor callback undertaken)
		assertFalse(work.isFlowRun, "Should not undertake flow, as function failed");
		assertEquals(0, work.callbackCount, "Should not undertake callback, as flow never run");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final Exception failure = new Exception("TEST");

		private final boolean isAsynchronousFlowFail;

		private final boolean isPendingFlow;

		private volatile AsynchronousFlow asynchronousFlow;

		private volatile boolean isFlowRun = false;

		private volatile int callbackCount = 0;

		private TestWork(boolean isAsynchronousFlowFail, boolean isPendingFlow) {
			this.isAsynchronousFlowFail = isAsynchronousFlowFail;
			this.isPendingFlow = isPendingFlow;
		}

		public void function(ReflectiveFlow flow, AsynchronousFlow asynchronousFlow) throws Exception {
			if (this.isPendingFlow) {
				flow.doFlow(null, (escalation) -> this.callbackCount++);
			}
			if (this.isAsynchronousFlowFail) {
				this.asynchronousFlow = asynchronousFlow;
			} else {
				asynchronousFlow.complete(null);
				throw this.failure;
			}
		}

		public void flow() {
			this.isFlowRun = true;
		}
	}

}
