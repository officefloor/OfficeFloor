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

package net.officefloor.frame.impl.execute.officefloor;

import java.lang.reflect.Field;
import java.util.Map;

import net.officefloor.frame.api.executive.ProcessIdentifier;
import net.officefloor.frame.api.team.Job;
import net.officefloor.frame.internal.structure.FunctionLoop;
import net.officefloor.frame.internal.structure.FunctionState;
import net.officefloor.frame.internal.structure.ProcessState;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.OfficeFrameTestCase;

/**
 * Tests the {@link ThreadLocalAwareExecutorImpl}.
 *
 * @author Daniel Sagenschneider
 */
public class ThreadLocalAwareExecutorImplTest extends OfficeFrameTestCase {

	/**
	 * {@link ThreadLocalAwareExecutorImpl} to test.
	 */
	private final ThreadLocalAwareExecutorImpl executor = new ThreadLocalAwareExecutorImpl();

	/**
	 * Ensure the {@link ProcessState} is no longer registered once complete.
	 * Otherwise, memory is leaked for each {@link ProcessState}.
	 */
	public void testReleaseProcessOnCompletion() throws Exception {

		// Undertake many processes
		for (int i = 0; i < 10; i++) {
			MockProcess process = new MockProcess();

			// Run in context
			boolean[] isJobRun = new boolean[] { false };
			this.executor.runInContext(process.function, new FunctionLoop() {

				@Override
				public void executeFunction(FunctionState function) {

					// Job should be run by the context thread (completing the process)
					Thread contextThread = Thread.currentThread();
					ThreadLocalAwareExecutorImplTest.this.executor.execute(process.createJob(() -> {
						assertSame("Should run job with context thread", contextThread, Thread.currentThread());
						isJobRun[0] = true;
						ThreadLocalAwareExecutorImplTest.this.executor.processComplete(process.processState);
					}));
				}

				@Override
				public void delegateFunction(FunctionState function) {
					fail("Should not delegate function");
				}
			});
			assertTrue("Should run job", isJobRun[0]);
		}

		// Ensure nothing registered for the completed processes
		assertEquals("Should not keep processes registered", 0, this.getRegistrations("processToExecutor").size());
		assertEquals("Should not keep thread registered", 0, this.getRegistrations("threadToExecutor").size());
	}

	/**
	 * Ensure able to execute {@link Job} for {@link ProcessState} that was not run
	 * in context (such as start up and recycle {@link ProcessState} instances). As
	 * there is no context {@link Thread}, the invoking {@link Thread} runs the
	 * {@link Job}.
	 */
	public void testExecuteJobForProcessNotRunInContext() throws Exception {
		MockProcess process = new MockProcess();
		Thread invokingThread = Thread.currentThread();
		Thread[] jobThread = new Thread[] { null };
		this.executor.execute(process.createJob(() -> jobThread[0] = Thread.currentThread()));
		assertSame("Should run job with invoking thread", invokingThread, jobThread[0]);
	}

	/**
	 * Obtains the registrations.
	 * 
	 * @param fieldName Name of field containing the registrations.
	 * @return Registrations.
	 */
	private Map<?, ?> getRegistrations(String fieldName) throws Exception {
		Field field = ThreadLocalAwareExecutorImpl.class.getDeclaredField(fieldName);
		field.setAccessible(true);
		return (Map<?, ?>) field.get(this.executor);
	}

	/**
	 * Mock {@link ProcessState}.
	 */
	private class MockProcess {

		private final ProcessIdentifier processIdentifier = new ProcessIdentifier() {
		};

		private final ProcessState processState = ThreadLocalAwareExecutorImplTest.this.createMock(ProcessState.class);

		private final ThreadState threadState = ThreadLocalAwareExecutorImplTest.this.createMock(ThreadState.class);

		private final FunctionState function = ThreadLocalAwareExecutorImplTest.this.createMock(FunctionState.class);

		private MockProcess() {
			org.easymock.EasyMock.expect(this.function.getThreadState()).andReturn(this.threadState).anyTimes();
			org.easymock.EasyMock.expect(this.threadState.getProcessState()).andReturn(this.processState).anyTimes();
			org.easymock.EasyMock.expect(this.processState.getProcessIdentifier()).andReturn(this.processIdentifier)
					.anyTimes();
			org.easymock.EasyMock.replay(this.function, this.threadState, this.processState);
		}

		private Job createJob(Runnable runnable) {
			return new Job() {

				@Override
				public ProcessIdentifier getProcessIdentifier() {
					return MockProcess.this.processIdentifier;
				}

				@Override
				public void run() {
					runnable.run();
				}

				@Override
				public void cancel(Throwable cause) {
					fail("Should not cancel job");
				}
			};
		}
	}

}
