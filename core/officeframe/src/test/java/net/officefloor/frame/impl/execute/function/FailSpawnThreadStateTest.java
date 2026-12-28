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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.executive.Executive;
import net.officefloor.frame.api.executive.ProcessIdentifier;
import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.source.TestSource;
import net.officefloor.frame.impl.execute.executive.DefaultExecutive;
import net.officefloor.frame.internal.structure.ProcessState;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures failing to spawn a {@link ThreadState} (for example, the
 * {@link Executor} rejecting it) is the failure of that {@link ThreadState},
 * so that the {@link ProcessState} is still able to complete.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class FailSpawnThreadStateTest {

	/**
	 * {@link ConstructTestSupport}.
	 */
	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure the {@link ProcessState} completes, with the failure handled by the
	 * {@link OfficeFloor} when there is no {@link FlowCallback} to handle it.
	 */
	@Test
	public void failSpawnWithoutCallback() throws Throwable {
		this.doTest(false);
	}

	/**
	 * Ensure the {@link FlowCallback} is provided the failure.
	 */
	@Test
	public void failSpawnWithCallback() throws Throwable {
		this.doTest(true);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isCallback Indicates if {@link FlowCallback} for the spawned
	 *                   {@link ThreadState}.
	 */
	private void doTest(boolean isCallback) throws Throwable {

		// Construct with executive that rejects spawning the thread state
		MockExecutive.isReject = false;
		this.construct.getOfficeFloorBuilder().setExecutive(MockExecutive.class);

		// Construct the functions
		TestWork work = new TestWork(isCallback);
		ReflectiveFunctionBuilder function = this.construct.constructFunction(work, "function");
		function.buildFlow("spawned", null, true);
		this.construct.constructFunction(work, "spawned");

		// Trigger the function
		boolean[] isComplete = new boolean[] { false };
		Throwable[] escalation = new Throwable[] { null };
		try {
			this.construct.triggerFunction("function", null, (failure) -> {
				escalation[0] = failure;
				isComplete[0] = true;
			});
		} finally {
			MockExecutive.isReject = false;
		}

		// Ensure the process completes
		assertTrue(isComplete[0], "Process should be complete");
		assertFalse(work.isSpawnedRun, "Should not run the spawned function");
		if (isCallback) {
			// Callback handles the failure
			assertEquals(1, work.callbackCount, "Should undertake the callback");
			assertSame(MockExecutive.FAILURE, work.callbackEscalation, "Callback should be provided the failure");
			assertNull(escalation[0], "Failure handled by callback");
		} else {
			// Failure of spawned thread state (so not failure of the main thread state)
			assertNull(escalation[0], "Should not be failure of main thread state");

			// As no callback, handled by OfficeFloor (as is any spawned thread state failure)
			Throwable topLevelEscalation = null;
			try {
				this.construct.validateNoTopLevelEscalation();
			} catch (Throwable ex) {
				topLevelEscalation = ex;
			}
			assertSame(MockExecutive.FAILURE, topLevelEscalation, "OfficeFloor should handle the failure");
		}
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final boolean isCallback;

		private volatile boolean isSpawnedRun = false;

		private volatile int callbackCount = 0;

		private volatile Throwable callbackEscalation = null;

		private TestWork(boolean isCallback) {
			this.isCallback = isCallback;
		}

		public void function(ReflectiveFlow flow) {
			MockExecutive.isReject = true;
			flow.doFlow(null, this.isCallback ? (escalation) -> {
				this.callbackCount++;
				this.callbackEscalation = escalation;
			} : null);
		}

		public void spawned() {
			this.isSpawnedRun = true;
		}
	}

	/**
	 * Mock {@link Executive} that rejects execution.
	 */
	@TestSource
	public static class MockExecutive extends DefaultExecutive {

		private static final RejectedExecutionException FAILURE = new RejectedExecutionException("TEST");

		private static volatile boolean isReject = false;

		@Override
		public Executor createExecutor(ProcessIdentifier processIdentifier) {
			Executor delegate = super.createExecutor(processIdentifier);
			return (runnable) -> {
				if (isReject) {
					throw FAILURE;
				}
				delegate.execute(runnable);
			};
		}
	}

}
