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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.Closure;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures the {@link ThreadState} completes when disregarding the
 * {@link Governance} on clean up of the {@link ThreadState} fails.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class _fail_DisregardGovernanceTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure the {@link Governance} failing to disregard is attempted only once.
	 */
	@Test
	public void disregardFails() throws Throwable {

		// Construct the managed object
		TestObject object = new TestObject("MO", this.construct);
		object.isRecycleFunction = true;
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the failing function
		Exception functionFailure = new Exception("FUNCTION");
		TestWork work = new TestWork(functionFailure);
		ReflectiveFunctionBuilder task = this.construct.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");

		// Provide governance (failing to disregard)
		TestGovernance govern = new TestGovernance(new Exception("DISREGARD"));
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

		// Failure to disregard is handled by OfficeFloor
		Exception disregardFailure = govern.disregardFailure;
		try {
			this.construct.validateNoTopLevelEscalation();
			fail("Should have failure to disregard handled by OfficeFloor");
		} catch (Throwable ex) {
			assertSame(disregardFailure, ex, "Should be failure to disregard");
		}

		// Should attempt disregard once and complete with failure of function
		assertEquals(1, govern.disregardCount, "Should attempt to disregard governance only once");
		assertEquals(0, govern.enforceCount, "Should not enforce governance");
		assertTrue(isComplete.value, "Process should be complete");
		assertSame(functionFailure, failure.value, "Should be failure of the function");
		assertSame(object, object.recycledManagedObject, "Managed object should be cleaned up");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final Exception failure;

		private TestWork(Exception failure) {
			this.failure = failure;
		}

		public void task(TestObject object) throws Exception {
			throw this.failure;
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private final Exception disregardFailure;

		private int enforceCount = 0;

		private int disregardCount = 0;

		private TestGovernance(Exception disregardFailure) {
			this.disregardFailure = disregardFailure;
		}

		public void enforce(TestObject[] extensions) {
			this.enforceCount++;
		}

		public void disregard(TestObject[] extensions) throws Exception {
			this.disregardCount++;

			// Fail (but stop failing should the disregard be attempted without end)
			if (this.disregardCount < 20) {
				throw this.disregardFailure;
			}
		}
	}

}
