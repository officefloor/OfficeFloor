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

package net.officefloor.frame.impl.execute.administration;

import net.officefloor.frame.api.administration.Administration;
import net.officefloor.frame.api.administration.GovernanceManager;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.ReflectiveGovernanceBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensure {@link Administration} manually managing {@link Governance} handles
 * the {@link Governance} not being in the expected state.
 *
 * @author Daniel Sagenschneider
 */
public class AdministerInactiveGovernanceTest extends AbstractOfficeConstructTestCase {

	/**
	 * Ensure enforcing inactive {@link Governance} does nothing (as nothing to
	 * enforce).
	 */
	public void testEnforceInactiveGovernance() throws Exception {
		TestGovernance governance = this.doTest(null, "postTaskEnforce");
		assertEquals("Should not enforce, as not active", 0, governance.enforceCount);
		assertEquals("Should not disregard", 0, governance.disregardCount);
	}

	/**
	 * Ensure disregarding inactive {@link Governance} does nothing (as nothing to
	 * disregard).
	 */
	public void testDisregardInactiveGovernance() throws Exception {
		TestGovernance governance = this.doTest(null, "postTaskDisregard");
		assertEquals("Should not enforce", 0, governance.enforceCount);
		assertEquals("Should not disregard, as not active", 0, governance.disregardCount);
	}

	/**
	 * Ensure activating active {@link Governance} does not again govern the
	 * {@link ManagedObject}.
	 */
	public void testActivateActiveGovernance() throws Exception {
		TestGovernance governance = this.doTest("preTaskActivateTwice", "postTaskEnforce");
		assertEquals("Should enforce the governance", 1, governance.enforceCount);
		assertEquals("Should only govern the managed object once", 1, governance.extensions.length);
		assertEquals("Should not disregard", 0, governance.disregardCount);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param preAdministration  Name of pre {@link Administration} method. May be
	 *                           <code>null</code> for none.
	 * @param postAdministration Name of post {@link Administration} method.
	 * @return {@link TestGovernance}.
	 */
	private TestGovernance doTest(String preAdministration, String postAdministration) throws Exception {

		// Manually manage governance
		this.getOfficeBuilder().setManuallyManageGovernance(true);

		// Construct the managed object
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(TestObject.class,
				(managedObject) -> (TestObject) managedObject);

		// Construct the functions
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("MO");
		this.bindManagedObject("MO", ManagedObjectScope.THREAD, task.getBuilder()).mapGovernance("GOVERNANCE");

		// Construct governance
		TestGovernance governance = new TestGovernance();
		ReflectiveGovernanceBuilder governanceBuilder = this.constructGovernance(governance, "GOVERNANCE");
		governanceBuilder.enforce("enforce");
		governanceBuilder.disregard("disregard");

		// Construct the administration
		if (preAdministration != null) {
			task.preAdminister(preAdministration).buildGovernance("GOVERNANCE");
		}
		task.postAdminister(postAdministration).buildGovernance("GOVERNANCE");

		// Invoke the function
		this.invokeFunction("task", null);
		assertTrue("Should run the function", work.isTaskRun);
		assertTrue("Should run the post administration", work.isPostTaskRun);

		// Return the governance
		return governance;
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private boolean isTaskRun = false;

		private boolean isPostTaskRun = false;

		public void preTaskActivateTwice(TestObject[] extensions, GovernanceManager governance) {
			governance.activateGovernance();
			governance.activateGovernance();
		}

		public void task(TestObject object) {
			this.isTaskRun = true;
		}

		public void postTaskEnforce(TestObject[] extensions, GovernanceManager governance) {
			this.isPostTaskRun = true;
			governance.enforceGovernance();
		}

		public void postTaskDisregard(TestObject[] extensions, GovernanceManager governance) {
			this.isPostTaskRun = true;
			governance.disregardGovernance();
		}
	}

	/**
	 * Test {@link Governance}.
	 */
	public class TestGovernance {

		private int enforceCount = 0;

		private int disregardCount = 0;

		private TestObject[] extensions = null;

		public void enforce(TestObject[] extensions) {
			this.enforceCount++;
			this.extensions = extensions;
		}

		public void disregard(TestObject[] extensions) {
			this.disregardCount++;
		}
	}

}
