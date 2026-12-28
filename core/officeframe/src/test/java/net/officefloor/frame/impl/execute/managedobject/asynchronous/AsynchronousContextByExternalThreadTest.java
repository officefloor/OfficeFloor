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

package net.officefloor.frame.impl.execute.managedobject.asynchronous;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.concurrent.locks.Lock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.api.managedobject.AsynchronousContext;
import net.officefloor.frame.api.managedobject.AsynchronousManagedObject;
import net.officefloor.frame.impl.execute.thread.ThreadStateImpl;
import net.officefloor.frame.internal.structure.LinkedListSet;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensure the {@link AsynchronousContext} of the
 * {@link AsynchronousManagedObject} can be used by an external {@link Thread}
 * (one not managed by the framework), without the external {@link Thread}
 * changing the {@link ThreadState} while another {@link Thread} has the
 * {@link ThreadState} locked.
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class AsynchronousContextByExternalThreadTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure start by external {@link Thread} waits on the {@link ThreadState}.
	 */
	@Test
	public void startByExternalThread() throws Exception {
		this.doTest(true);
	}

	/**
	 * Ensure complete by external {@link Thread} waits on the {@link ThreadState}.
	 */
	@Test
	public void completeByExternalThread() throws Exception {
		this.doTest(false);
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isStart <code>true</code> to start asynchronous operation. Otherwise,
	 *                completes the asynchronous operation.
	 */
	private void doTest(boolean isStart) throws Exception {

		// Construct the asynchronous managed object
		TestObject object = new TestObject("MO", this.construct);
		object.isAsynchronousManagedObject = true;
		object.managedObjectBuilder.setTimeout(100000);

		// Invoke the function (asynchronous flow keeps the process active)
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.construct.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.PROCESS);
		task.buildAsynchronousFlow();
		this.construct.triggerFunction("task", null, null);
		assertNotNull(work.threadState, "Should have thread state");

		// Obtain the thread state lock and its active flows
		Lock lock = (Lock) getFieldValue(work.threadState, "lock");
		LinkedListSet<?, ?> activeFlows = (LinkedListSet<?, ?>) getFieldValue(work.threadState, "activeFlows");

		// Lock the thread state (as would a thread executing its functions)
		boolean[] isOperationRun = new boolean[] { false };
		Thread external;
		lock.lock();
		try {
			Object lastFlow = activeFlows.getTail();

			// Use the asynchronous context with external thread
			external = new Thread(() -> {
				if (isStart) {
					object.asynchronousContext.start(() -> isOperationRun[0] = true);
				} else {
					object.asynchronousContext.complete(() -> isOperationRun[0] = true);
				}
			});
			external.start();

			// Wait until external thread is waiting on the thread state
			while ((external.getState() == Thread.State.NEW) || (external.getState() == Thread.State.RUNNABLE)) {
				Thread.yield();
			}

			// Should not change thread state, as locked by this thread
			assertTrue(external.isAlive(), "External thread should be waiting on the thread state");
			assertSame(lastFlow, activeFlows.getTail(),
					"External thread should not change the thread state while locked by another thread");
			assertFalse(isOperationRun[0], "Should not run operation while thread state locked by another thread");

		} finally {
			lock.unlock();
		}

		// With thread state available, should now undertake the operation
		external.join(10 * 1000);
		assertFalse(external.isAlive(), "External thread should complete");
		assertTrue(isOperationRun[0], "Should run the operation");

		// Allow the process to complete
		work.flow.complete(null);
	}

	/**
	 * Obtains the value of the field from the {@link ThreadStateImpl}.
	 * 
	 * @param threadState {@link ThreadStateImpl}.
	 * @param fieldName   Name of the field.
	 * @return Value of the field.
	 */
	private static Object getFieldValue(ThreadStateImpl threadState, String fieldName) throws Exception {
		Field field = ThreadStateImpl.class.getDeclaredField(fieldName);
		field.setAccessible(true);
		return field.get(threadState);
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private volatile ThreadStateImpl threadState;

		private volatile AsynchronousFlow flow;

		public void task(TestObject object, AsynchronousFlow flow) throws Exception {
			this.flow = flow;

			// Obtain the thread state executing this function
			Field activeField = ThreadStateImpl.class.getDeclaredField("activeThreadState");
			activeField.setAccessible(true);
			Object active = ((ThreadLocal<?>) activeField.get(null)).get();
			Field threadStateField = active.getClass().getDeclaredField("threadState");
			threadStateField.setAccessible(true);
			this.threadState = (ThreadStateImpl) threadStateField.get(active);
		}
	}

}
