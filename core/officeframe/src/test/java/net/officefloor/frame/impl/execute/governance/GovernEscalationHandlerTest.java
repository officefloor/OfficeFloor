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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.officefloor.frame.api.escalate.Escalation;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensure the {@link Governance} of a failed function is disregarded, when the
 * {@link Escalation} handler requires the same {@link Governance}. The
 * {@link Escalation} handler is then under new {@link Governance}.
 *
 * @author Daniel Sagenschneider
 */
public class GovernEscalationHandlerTest extends AbstractOfficeConstructTestCase {

	/**
	 * Ensure for {@link Escalation} handler of the function.
	 */
	public void testFunctionEscalationHandler() throws Exception {
		this.doTest(false, false, "task", "disregard[FAILED]", "handle", "enforce[FAILED, HANDLED]");
	}

	/**
	 * Ensure the {@link Governance} is kept when also required by the function
	 * awaiting on the failed function. That function continues on within its
	 * {@link Governance}, so the {@link Escalation} handler is within it.
	 */
	public void testKeepGovernanceRequiredByCallerOfFailedFunction() throws Exception {
		// (Flow of the failed function completes on starting to handle the failure.
		// Therefore, the callback is before the handler.)
		this.doTest(false, true, "caller", "task", "callback", "handle", "enforce[CALLER, FAILED, HANDLED]");
	}

	/**
	 * Ensure for {@link Escalation} handler of the office.
	 */
	public void testOfficeEscalationHandler() throws Exception {
		this.doTest(true, false, "task", "disregard[FAILED]", "handle", "enforce[FAILED, HANDLED]");
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isOfficeEscalation <code>true</code> for the office to handle the
	 *                           {@link Escalation}.
	 * @param isGovernedCaller   <code>true</code> for the failed function to be
	 *                           invoked by a function requiring the same
	 *                           {@link Governance}.
	 * @param expectedEvents     Expected events.
	 */
	private void doTest(boolean isOfficeEscalation, boolean isGovernedCaller, String... expectedEvents)
			throws Exception {

		// Construct the managed objects (one for function, other for handler)
		TestObject failed = new TestObject("FAILED", this);
		failed.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);
		TestObject caller = new TestObject("CALLER", this);
		caller.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);
		TestObject handled = new TestObject("HANDLED", this);
		handled.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the function and handler (both requiring the governance)
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("FAILED", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");
		ReflectiveFunctionBuilder handle = this.constructFunction(work, "handle");
		handle.buildParameter();
		handle.buildObject("HANDLED", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		handle.getBuilder().addGovernance("GOVERNANCE");
		if (isOfficeEscalation) {
			this.getOfficeBuilder().addEscalation(Exception.class, "handle");
		} else {
			task.getBuilder().addEscalation(Exception.class, "handle");
		}

		// Construct the caller (also requiring the governance)
		if (isGovernedCaller) {
			ReflectiveFunctionBuilder call = this.constructFunction(work, "caller");
			call.buildObject("CALLER", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
			call.buildFlow("task", null, false);
			call.getBuilder().addGovernance("GOVERNANCE");
		}

		// Provide governance
		TestGovernance govern = new TestGovernance(work, caller, failed, handled);
		ReflectiveGovernanceBuilder governance = this.constructGovernance(govern, "GOVERNANCE");
		governance.enforce("enforce");
		governance.disregard("disregard");

		// Invoke the function
		this.invokeFunction(isGovernedCaller ? "caller" : "task", null);

		// Without a caller requiring the governance, the governance of the failed
		// function is disregarded, with the handler then under new governance that is
		// enforced. (As the managed object of the failed function is still bound to
		// the thread, the new governance also governs it.)
		assertEquals("Incorrect governance", Arrays.asList(expectedEvents), work.events);
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final List<String> events = new ArrayList<>();

		public void caller(TestObject object, ReflectiveFlow flow) {
			this.events.add("caller");
			flow.doFlow(null, (escalation) -> {
				assertNull("Failure should be handled by the escalation handler", escalation);
				this.events.add("callback");
			});
		}

		public void task(TestObject object) throws Exception {
			this.events.add("task");
			throw new Exception("TEST");
		}

		public void handle(Exception escalation, TestObject object) {
			this.events.add("handle");
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private final TestWork work;

		private final TestObject caller;

		private final TestObject failed;

		private final TestObject handled;

		private TestGovernance(TestWork work, TestObject caller, TestObject failed, TestObject handled) {
			this.work = work;
			this.caller = caller;
			this.failed = failed;
			this.handled = handled;
		}

		public void enforce(TestObject[] extensions) {
			this.work.events.add("enforce" + this.names(extensions));
		}

		public void disregard(TestObject[] extensions) {
			this.work.events.add("disregard" + this.names(extensions));
		}

		private String names(TestObject[] extensions) {
			List<String> names = new ArrayList<>();
			for (TestObject extension : extensions) {
				names.add(extension == this.caller ? "CALLER"
						: extension == this.failed ? "FAILED" : extension == this.handled ? "HANDLED" : "UNKNOWN");
			}
			return names.toString();
		}
	}

}
