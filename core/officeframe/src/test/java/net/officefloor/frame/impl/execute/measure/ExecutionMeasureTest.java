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

package net.officefloor.frame.impl.execute.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.manage.FunctionManager;
import net.officefloor.frame.api.manage.Office;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.team.Job;
import net.officefloor.frame.api.team.Team;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;
import net.officefloor.test.StressTest;

/**
 * Measures the cost of executing a process (time, memory allocated and
 * {@link Job} instances assigned to the default {@link Team}).
 * <p>
 * This reports the measures (lines starting <code>MEASURE</code>) and only
 * asserts the processes complete.
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class ExecutionMeasureTest {

	/**
	 * Number of processes to measure.
	 */
	private int processCount = Integer.getInteger("officefloor.measure.process.count", 200_000);

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Chain of functions.
	 */
	@StressTest
	public void functionChain() throws Exception {
		this.constructChain(false);
		this.doMeasure("5 functions");
	}

	/**
	 * Chain of functions each using a {@link ManagedObject} (sourced on the thread
	 * requiring it).
	 */
	@StressTest
	public void functionChainWithManagedObject() throws Exception {
		this.constructChain(true);
		this.doMeasure("5 functions with thread managed object");
	}

	/**
	 * {@link Job} instances assigned to the default {@link Team} for a
	 * {@link ManagedObject} sourced on the thread requiring it.
	 */
	@Test
	public void defaultTeamJobsForManagedObject() throws Exception {

		// Default team counting the jobs (running them with the assigning thread)
		AtomicInteger jobCount = new AtomicInteger(0);
		this.construct.constructTeam("DEFAULT", new Team() {

			@Override
			public void startWorking() {
			}

			@Override
			public void assignJob(Job job) {
				jobCount.incrementAndGet();
				job.run();
			}

			@Override
			public void stopWorking() {
			}
		});
		this.construct.getOfficeBuilder().setDefaultTeam("DEFAULT");

		// Few processes, as checking the jobs (rather than measuring)
		this.processCount = 1_000;
		this.constructChain(true);
		this.doMeasure("5 functions with thread managed object (default team)");
		System.out.println("MEASURE default team jobs per process: " + (jobCount.get() / (double) (this.processCount * 2)));
		assertEquals(0, jobCount.get(),
				"Should be no jobs for the default team, as managed object sourced by the thread requiring it");
	}

	/**
	 * Constructs the chain of functions.
	 */
	private void constructChain(boolean isManagedObject) {
		if (isManagedObject) {
			new TestObject("MO", this.construct);
		}
		TestWork work = new TestWork();
		for (int i = 1; i <= 5; i++) {
			ReflectiveFunctionBuilder function = this.construct.constructFunction(work,
					(isManagedObject ? "object" : "function") + i);
			if (isManagedObject) {
				if (i == 1) {
					function.buildObject("MO", ManagedObjectScope.THREAD);
				} else {
					function.buildObject("MO");
				}
			}
			if (i < 5) {
				function.setNextFunction((isManagedObject ? "object" : "function") + (i + 1));
			}
		}
		this.name = (isManagedObject ? "object" : "function") + 1;
		this.work = work;
	}

	private String name;

	private TestWork work;

	/**
	 * Undertakes the measure.
	 */
	private void doMeasure(String description) throws Exception {

		// Open and obtain the function
		Office office = this.construct.triggerFunction(this.name, null, null);
		FunctionManager function = office.getFunctionManager(this.name);

		// Warm up
		for (int i = 0; i < this.processCount - 1; i++) {
			function.invokeProcess(null, null);
		}
		assertEquals(this.processCount, this.work.completeCount, "Processes should run with the invoking thread");

		// Measure
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory
				.getThreadMXBean();
		long threadId = Thread.currentThread().getId();
		long startBytes = threads.getThreadAllocatedBytes(threadId);
		long startTime = System.nanoTime();
		for (int i = 0; i < this.processCount; i++) {
			function.invokeProcess(null, null);
		}
		long nanos = System.nanoTime() - startTime;
		long bytes = threads.getThreadAllocatedBytes(threadId) - startBytes;
		assertEquals(this.processCount * 2, this.work.completeCount, "All processes should be complete");
		System.out.println("MEASURE " + description + ": " + (nanos / this.processCount) + " ns per process, "
				+ (bytes / this.processCount) + " bytes per process");
	}

	/**
	 * Functionality.
	 */
	public static class TestWork {

		private int completeCount = 0;

		public void function1() {
		}

		public void function2() {
		}

		public void function3() {
		}

		public void function4() {
		}

		public void function5() {
			this.completeCount++;
		}

		public void object1(TestObject object) {
		}

		public void object2(TestObject object) {
		}

		public void object3(TestObject object) {
		}

		public void object4(TestObject object) {
		}

		public void object5(TestObject object) {
			this.completeCount++;
		}
	}

}
