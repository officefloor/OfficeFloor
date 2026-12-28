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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.team.Team;
import net.officefloor.frame.test.BackPressureTeamSource;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensure handles the default {@link Team} being overloaded, when a
 * {@link ManagedFunction} is delegated to it (rather than the default
 * {@link Team} being attempted again without end).
 *
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class BackPressureDefaultTeamTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure the back pressure failure is escalated, with the thread delegating to
	 * the overloaded default {@link Team} handling the failure (so the back
	 * pressure slows that thread).
	 */
	@Test
	public void backPressureFromDefaultTeam() throws Throwable {

		// Default team is overloaded
		this.construct.constructTeam("DEFAULT", BackPressureTeamSource.class);
		this.construct.getOfficeBuilder().setDefaultTeam("DEFAULT");

		// Function awaiting on asynchronous flow, then continuing to next function
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder trigger = this.construct.constructFunction(work, "trigger");
		trigger.buildAsynchronousFlow();
		trigger.setNextFunction("next");
		this.construct.constructFunction(work, "next");

		// Trigger the function
		boolean[] isComplete = new boolean[] { false };
		Throwable[] escalation = new Throwable[] { null };
		this.construct.triggerFunction("trigger", null, (failure) -> {
			escalation[0] = failure;
			isComplete[0] = true;
		});
		assertNotNull(work.flow, "Should be waiting on asynchronous flow");
		assertFalse(isComplete[0], "Process should be waiting on asynchronous flow");

		// Complete asynchronous flow from external thread (delegates to default team)
		Throwable[] completeFailure = new Throwable[] { null };
		Thread external = new Thread(() -> {
			try {
				work.flow.complete(null);
			} catch (Throwable ex) {
				completeFailure[0] = ex;
			}
		});
		external.start();
		external.join(10 * 1000);
		assertFalse(external.isAlive(), "Should complete the asynchronous flow");

		// Ensure back pressure is escalated
		assertNull(completeFailure[0], "Should not fail completing the asynchronous flow");
		assertTrue(isComplete[0], "Process should be complete");
		assertSame(BackPressureTeamSource.BACK_PRESSURE_EXCEPTION, escalation[0], "Should escalate the back pressure");
		assertFalse(work.isNext, "Should not continue to next function, as back pressure");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private volatile AsynchronousFlow flow;

		private volatile boolean isNext = false;

		public void trigger(AsynchronousFlow flow) {
			this.flow = flow;
		}

		public void next() {
			this.isNext = true;
		}
	}

}
