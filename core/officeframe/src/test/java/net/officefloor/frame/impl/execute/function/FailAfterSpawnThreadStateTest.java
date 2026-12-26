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

import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.internal.structure.Flow;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;

/**
 * Ensure the failure of a {@link ManagedFunction} is handled, when it has
 * invoked a {@link Flow} to spawn a {@link ThreadState} before failing.
 *
 * @author Daniel Sagenschneider
 */
public class FailAfterSpawnThreadStateTest extends AbstractOfficeConstructTestCase {

	/**
	 * Ensure handle failure after spawning {@link ThreadState}.
	 */
	public void testFailAfterSpawn() throws Exception {
		this.doTest(false, 1);
	}

	/**
	 * Ensure handle failure after spawning {@link ThreadState} with
	 * {@link FlowCallback}.
	 */
	public void testFailAfterSpawnWithCallback() throws Exception {
		this.doTest(true, 1);
	}

	/**
	 * Ensure handle failure after spawning multiple {@link ThreadState} instances.
	 */
	public void testFailAfterMultipleSpawns() throws Exception {
		this.doTest(false, 3);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isCallback Whether to provide a {@link FlowCallback}.
	 * @param spawnCount Number of times to spawn.
	 */
	private void doTest(boolean isCallback, int spawnCount) throws Exception {

		// Construct the functions
		TestWork work = new TestWork(isCallback, spawnCount);
		ReflectiveFunctionBuilder trigger = this.constructFunction(work, "trigger");
		trigger.buildFlow("spawn", null, true);
		this.constructFunction(work, "spawn");

		// Undertake the function
		Throwable escalation = null;
		try {
			this.invokeFunction("trigger", null);
		} catch (Throwable ex) {
			escalation = ex;
		}

		// Ensure the failure of the function is the escalation
		// (test support propagates the escalation as the cause of an assertion failure)
		assertNotNull("Should escalate the failure of the function", escalation);
		assertSame("Should escalate the failure of the function", work.failure, escalation.getCause());

		// As the function failed, its flows are not undertaken
		assertFalse("Should not spawn, as function failed", work.isSpawned);
		assertFalse("Should not callback, as function failed", work.isCallback);
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final Exception failure = new Exception("TEST");

		private final boolean isProvideCallback;

		private final int spawnCount;

		private volatile boolean isSpawned = false;

		private volatile boolean isCallback = false;

		public TestWork(boolean isProvideCallback, int spawnCount) {
			this.isProvideCallback = isProvideCallback;
			this.spawnCount = spawnCount;
		}

		public void trigger(ReflectiveFlow flow) throws Exception {
			for (int i = 0; i < this.spawnCount; i++) {
				flow.doFlow(null, this.isProvideCallback ? (escalation) -> this.isCallback = true : null);
			}
			throw this.failure;
		}

		public void spawn() {
			this.isSpawned = true;
		}
	}

}
