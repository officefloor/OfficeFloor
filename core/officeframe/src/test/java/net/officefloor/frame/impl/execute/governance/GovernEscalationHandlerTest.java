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
import net.officefloor.frame.test.Closure;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensure the {@link Governance} configured on the {@link Escalation} handler
 * decides the outcome of the {@link Governance} of the failed function:
 * <ul>
 * <li>handler requires the same {@link Governance}: it continues, and is
 * enforced once the handler completes</li>
 * <li>handler does not require it: it is disregarded before the handler is
 * run</li>
 * </ul>
 * This is the same for the handler of the function and the handler of the
 * office.
 *
 * @author Daniel Sagenschneider
 */
public class GovernEscalationHandlerTest extends AbstractOfficeConstructTestCase {

	/**
	 * Function handler requiring the {@link Governance} continues it.
	 */
	public void testFunctionHandlerWithGovernance() throws Exception {
		this.doTest(Handler.FUNCTION, true, false, false, "task", "handle", "enforce[FAILED, HANDLED]");
	}

	/**
	 * Function handler not requiring the {@link Governance} has it disregarded
	 * first.
	 */
	public void testFunctionHandlerWithoutGovernance() throws Exception {
		// (Managed objects of the handler are loaded before its governance is set up.
		// Therefore, they are also disregarded, which is before the handler uses them.)
		this.doTest(Handler.FUNCTION, false, false, false, "task", "disregard[FAILED, HANDLED]", "handle");
	}

	/**
	 * Office handler requiring the {@link Governance} continues it.
	 */
	public void testOfficeHandlerWithGovernance() throws Exception {
		this.doTest(Handler.OFFICE, true, false, false, "task", "handle", "enforce[FAILED, HANDLED]");
	}

	/**
	 * Office handler not requiring the {@link Governance} has it disregarded
	 * first.
	 */
	public void testOfficeHandlerWithoutGovernance() throws Exception {
		// (Managed objects of the handler are loaded before its governance is set up.
		// Therefore, they are also disregarded, which is before the handler uses them.)
		this.doTest(Handler.OFFICE, false, false, false, "task", "disregard[FAILED, HANDLED]", "handle");
	}

	/**
	 * Failure of the function handler disregards the {@link Governance} it
	 * continued.
	 */
	public void testFunctionHandlerWithGovernanceFails() throws Exception {
		this.doTest(Handler.FUNCTION, true, true, false, "task", "handle", "disregard[FAILED, HANDLED]");
	}

	/**
	 * Failure of the office handler disregards the {@link Governance} it continued.
	 */
	public void testOfficeHandlerWithGovernanceFails() throws Exception {
		this.doTest(Handler.OFFICE, true, true, false, "task", "handle", "disregard[FAILED, HANDLED]");
	}

	/**
	 * {@link Governance} continues when also required by the function awaiting on
	 * the failed function.
	 */
	public void testFunctionHandlerWithGovernanceOfCaller() throws Exception {
		// (Flow of the failed function completes on starting to handle the failure.
		// Therefore, the callback is before the handler.)
		this.doTest(Handler.FUNCTION, true, false, true, "caller", "task", "callback", "handle",
				"enforce[CALLER, FAILED, HANDLED]");
	}

	/**
	 * Where the {@link Escalation} handler is configured.
	 */
	private static enum Handler {
		FUNCTION, OFFICE
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param handler           Where the {@link Escalation} handler is configured.
	 * @param isGovernedHandler <code>true</code> for the handler to require the
	 *                          {@link Governance}.
	 * @param isHandlerFailure  <code>true</code> for the handler to fail.
	 * @param isGovernedCaller  <code>true</code> for the failed function to be
	 *                          invoked by a function requiring the same
	 *                          {@link Governance}.
	 * @param expectedEvents    Expected events.
	 */
	private void doTest(Handler handler, boolean isGovernedHandler, boolean isHandlerFailure, boolean isGovernedCaller,
			String... expectedEvents) throws Exception {

		// Construct the managed objects
		TestObject caller = this.createGovernedObject("CALLER");
		TestObject failed = this.createGovernedObject("FAILED");
		TestObject handled = this.createGovernedObject("HANDLED");

		// Construct the function requiring the governance
		TestWork work = new TestWork(isHandlerFailure);
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("FAILED", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");

		// Construct the handler
		ReflectiveFunctionBuilder handle = this.constructFunction(work, "handle");
		handle.buildParameter();
		handle.buildObject("HANDLED", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		if (isGovernedHandler) {
			handle.getBuilder().addGovernance("GOVERNANCE");
		}
		switch (handler) {
		case FUNCTION:
			task.getBuilder().addEscalation(TestException.class, "handle");
			break;
		case OFFICE:
			this.getOfficeBuilder().addEscalation(TestException.class, "handle");
			break;
		}

		// Construct the caller (also requiring the governance)
		if (isGovernedCaller) {
			ReflectiveFunctionBuilder call = this.constructFunction(work, "caller");
			call.buildObject("CALLER", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
			call.buildFlow("task", null, false);
			call.getBuilder().addGovernance("GOVERNANCE");
		}

		// Provide governance
		ReflectiveGovernanceBuilder governance = this
				.constructGovernance(new TestGovernance(work, caller, failed, handled), "GOVERNANCE");
		governance.enforce("enforce");
		governance.disregard("disregard");

		// Invoke the function
		Closure<Throwable> failure = new Closure<>();
		this.triggerFunction(isGovernedCaller ? "caller" : "task", null, (escalation) -> failure.value = escalation);

		// Ensure correct governance (and only failure of handler is not handled)
		assertEquals("Incorrect governance", Arrays.asList(expectedEvents), work.events);
		assertSame("Incorrect failure", work.handlerFailure, failure.value);
	}

	/**
	 * Creates {@link TestObject} that may be under {@link Governance}.
	 * 
	 * @param name Name of the {@link TestObject}.
	 * @return {@link TestObject}.
	 */
	private TestObject createGovernedObject(String name) {
		TestObject object = new TestObject(name, this);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);
		return object;
	}

	/**
	 * Failure of the function.
	 */
	public static class TestException extends Exception {
		private static final long serialVersionUID = 1L;
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final List<String> events = new ArrayList<>();

		private final RuntimeException handlerFailure;

		private TestWork(boolean isHandlerFailure) {
			this.handlerFailure = isHandlerFailure ? new RuntimeException("HANDLER") : null;
		}

		public void caller(TestObject object, ReflectiveFlow flow) {
			this.events.add("caller");
			flow.doFlow(null, (escalation) -> {
				assertNull("Failure should be handled by the escalation handler", escalation);
				this.events.add("callback");
			});
		}

		public void task(TestObject object) throws TestException {
			this.events.add("task");
			throw new TestException();
		}

		public void handle(TestException escalation, TestObject object) {
			this.events.add("handle");
			if (this.handlerFailure != null) {
				throw this.handlerFailure;
			}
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
