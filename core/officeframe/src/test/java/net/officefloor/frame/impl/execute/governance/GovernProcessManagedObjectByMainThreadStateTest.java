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

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ProcessState;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * <p>
 * Ensure a {@link ManagedObject} bound to the {@link ProcessState} is only
 * governed by the {@link Governance} of the main {@link ThreadState}.
 * <p>
 * {@link Governance} is specific to the {@link ThreadState}. Having only the
 * main {@link ThreadState} govern keeps the state of the {@link ManagedObject}
 * predictable. Other {@link ThreadState} instances use the
 * {@link ManagedObject} within the {@link Governance} of the main
 * {@link ThreadState}.
 *
 * @author Daniel Sagenschneider
 */
public class GovernProcessManagedObjectByMainThreadStateTest extends AbstractOfficeConstructTestCase {

	/**
	 * Ensure the {@link Governance} of the spawned {@link ThreadState} does not
	 * govern the {@link ManagedObject}.
	 */
	public void testNotGovernedBySpawnedThreadState() throws Exception {
		this.doTest(true, false, false, 0);
	}

	/**
	 * Ensure only the {@link Governance} of the main {@link ThreadState} governs
	 * the {@link ManagedObject}, when both {@link ThreadState} instances have the
	 * {@link Governance} active.
	 */
	public void testOnlyGovernedByMainThreadState() throws Exception {
		this.doTest(true, true, false, 0, 1);
	}

	/**
	 * Ensure the {@link Governance} of the main {@link ThreadState} governs the
	 * {@link ManagedObject}, even when first used by the spawned
	 * {@link ThreadState}.
	 */
	public void testGovernedByMainThreadStateWhenFirstUsedBySpawnedThreadState() throws Exception {
		this.doTest(false, false, true, 0, 1);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isTaskUseObject           Whether the function of the main
	 *                                  {@link ThreadState} uses the
	 *                                  {@link ManagedObject} before spawning.
	 * @param isTaskGoverned            Whether that function requires the
	 *                                  {@link Governance}.
	 * @param isGovernAfterSpawn        Whether to have a governed function in the
	 *                                  main {@link ThreadState} use the
	 *                                  {@link ManagedObject} after the spawned
	 *                                  {@link ThreadState} completes.
	 * @param expectedGovernedObjects   Expected number of {@link ManagedObject}
	 *                                  instances governed for each enforcing of
	 *                                  the {@link Governance}. The spawned
	 *                                  {@link ThreadState} enforces first.
	 */
	private void doTest(boolean isTaskUseObject, boolean isTaskGoverned, boolean isGovernAfterSpawn,
			Integer... expectedGovernedObjects) throws Exception {

		// Construct the managed object
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the function of main thread state
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.constructFunction(work, isTaskUseObject ? "taskWithObject" : "task");
		if (isTaskUseObject) {
			task.buildObject("MO", ManagedObjectScope.PROCESS).mapGovernance("GOVERNANCE");
		}
		task.buildFlow("spawned", null, true);
		if (isTaskGoverned) {
			task.getBuilder().addGovernance("GOVERNANCE");
		}

		// Construct the governed function of spawned thread state
		ReflectiveFunctionBuilder spawned = this.constructFunction(work, "spawned");
		if (isTaskUseObject) {
			spawned.buildObject("MO");
		} else {
			spawned.buildObject("MO", ManagedObjectScope.PROCESS).mapGovernance("GOVERNANCE");
		}
		spawned.getBuilder().addGovernance("GOVERNANCE");

		// Construct governed function of main thread state after spawned thread state
		if (isGovernAfterSpawn) {
			task.setNextFunction("after");
			ReflectiveFunctionBuilder after = this.constructFunction(work, "after");
			after.buildObject("MO");
			after.getBuilder().addGovernance("GOVERNANCE");
		}

		// Provide governance
		TestGovernance govern = new TestGovernance();
		ReflectiveGovernanceBuilder governance = this.constructGovernance(govern, "GOVERNANCE");
		governance.enforce("enforce");

		// Invoke the function
		this.invokeFunction(isTaskUseObject ? "taskWithObject" : "task", null);

		// Ensure functions run
		assertTrue("Should run spawned function", work.isSpawned);
		assertEquals("Incorrect running of function after spawned", isGovernAfterSpawn, work.isAfter);

		// Ensure managed object governed for each enforcing of governance
		assertEquals("Incorrect number of managed objects governed (for each enforcing of governance)",
				Arrays.asList(expectedGovernedObjects), govern.governedObjectCounts);
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private volatile boolean isSpawned = false;

		private volatile boolean isAfter = false;

		public void taskWithObject(TestObject object, ReflectiveFlow flow) {
			flow.doFlow(null, (escalation) -> {
			});
		}

		public void task(ReflectiveFlow flow) {
			flow.doFlow(null, (escalation) -> {
			});
		}

		public void spawned(TestObject object) {
			this.isSpawned = true;
		}

		public void after(TestObject object) {
			this.isAfter = true;
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private final List<Integer> governedObjectCounts = new CopyOnWriteArrayList<>();

		public void enforce(TestObject[] extensions) {
			this.governedObjectCounts.add(extensions.length);
		}
	}

}
