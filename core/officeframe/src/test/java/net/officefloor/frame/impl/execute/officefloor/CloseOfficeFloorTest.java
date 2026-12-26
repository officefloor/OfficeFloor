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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.build.OfficeFloorEvent;
import net.officefloor.frame.api.build.OfficeFloorListener;
import net.officefloor.frame.api.executive.Executive;
import net.officefloor.frame.api.executive.ExecutiveStartContext;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.function.ManagedFunctionFactory;
import net.officefloor.frame.api.function.NameAwareManagedFunctionFactory;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.source.ManagedObjectExecuteContext;
import net.officefloor.frame.api.managedobject.source.ManagedObjectService;
import net.officefloor.frame.api.managedobject.source.ManagedObjectServiceContext;
import net.officefloor.frame.api.managedobject.source.ManagedObjectSource;
import net.officefloor.frame.api.managedobject.source.impl.AbstractManagedObjectSource;
import net.officefloor.frame.api.source.TestSource;
import net.officefloor.frame.api.team.Job;
import net.officefloor.frame.api.team.Team;
import net.officefloor.frame.impl.execute.executive.DefaultExecutive;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures closing the {@link OfficeFloor} stops everything that was started,
 * even if stopping some of it fails.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class CloseOfficeFloorTest {

	/**
	 * {@link ConstructTestSupport}.
	 */
	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure failure in closing does not stop the remaining from being closed.
	 */
	@Test
	public void closeAllDespiteFailures() throws Exception {

		// Construct the OfficeFloor
		MockExecutive.reset();
		this.construct.getOfficeFloorBuilder().setExecutive(MockExecutive.class);
		MockManagedObjectSource mos = new MockManagedObjectSource();
		this.construct.constructManagedObject("MO", mos, this.construct.getOfficeName());
		MockTeam team = new MockTeam();
		this.construct.constructTeam("TEAM", team);
		MockListener listener = new MockListener();
		this.construct.getOfficeFloorBuilder().addOfficeFloorListener(listener);
		OfficeFloor officeFloor = this.construct.constructOfficeFloor();

		// Open the OfficeFloor
		officeFloor.openOfficeFloor();
		assertTrue(team.isStarted, "Team should be started");
		assertTrue(MockExecutive.isStarted, "Executive should be started");

		// Close the OfficeFloor (service and managed object source fail to stop)
		try {
			officeFloor.closeOfficeFloor();
			fail("Should not successfully close");
		} catch (Exception ex) {
			assertSame(mos.serviceFailure, ex, "Should report the first failure");
			assertEquals(1, ex.getSuppressed().length, "Should also report further failure");
			assertSame(mos.stopFailure, ex.getSuppressed()[0], "Incorrect further failure");
		}

		// Ensure the remaining is still stopped
		assertTrue(mos.isStopAttempted, "Should attempt to stop managed object source");
		assertTrue(team.isStopped, "Team should be stopped");
		assertTrue(MockExecutive.isStopped, "Executive should be stopped");
		assertEquals(1, listener.closedCount, "Listener should be notified of close");

		// Ensure closing again does nothing
		officeFloor.closeOfficeFloor();
		assertEquals(1, listener.closedCount, "Should only notify of close once");
	}

	/**
	 * Ensure failing to open (before the {@link OfficeFloor} is available) stops
	 * the {@link Executive}.
	 */
	@Test
	public void failEarlyInOpenStopsExecutive() throws Exception {

		// Construct the OfficeFloor (with function failing the open)
		MockExecutive.reset();
		this.construct.getOfficeFloorBuilder().setExecutive(MockExecutive.class);
		FailOpenFunctionFactory factory = new FailOpenFunctionFactory();
		this.construct.getOfficeBuilder().addManagedFunction("function", factory);
		MockListener listener = new MockListener();
		this.construct.getOfficeFloorBuilder().addOfficeFloorListener(listener);
		OfficeFloor officeFloor = this.construct.constructOfficeFloor();

		// Fail to open the OfficeFloor
		try {
			officeFloor.openOfficeFloor();
			fail("Should not successfully open");
		} catch (RuntimeException ex) {
			assertSame(factory.failure, ex, "Incorrect open failure");
		}
		assertTrue(MockExecutive.isStarted, "Executive should have been started");
		assertEquals(0, listener.openedCount, "Should not notify opened");

		// Ensure what was started is stopped
		assertTrue(MockExecutive.isStopped, "Executive should be stopped");
		assertEquals(1, listener.closedCount, "Listener should be notified of close");
	}

	/**
	 * Mock {@link Executive}.
	 */
	@TestSource
	public static class MockExecutive extends DefaultExecutive {

		private static volatile boolean isStarted = false;

		private static volatile boolean isStopped = false;

		private static void reset() {
			isStarted = false;
			isStopped = false;
		}

		@Override
		public void startManaging(ExecutiveStartContext context) throws Exception {
			isStarted = true;
			super.startManaging(context);
		}

		@Override
		public void stopManaging() throws Exception {
			isStopped = true;
			super.stopManaging();
		}
	}

	/**
	 * Mock {@link ManagedObjectSource} that fails to stop.
	 */
	@TestSource
	private static class MockManagedObjectSource extends AbstractManagedObjectSource<None, None>
			implements ManagedObject {

		private final RuntimeException serviceFailure = new RuntimeException("TEST SERVICE");

		private final RuntimeException stopFailure = new RuntimeException("TEST STOP");

		private volatile boolean isStopAttempted = false;

		@Override
		protected void loadSpecification(SpecificationContext context) {
			// No specification
		}

		@Override
		protected void loadMetaData(MetaDataContext<None, None> context) throws Exception {
			context.setObjectClass(this.getClass());
		}

		@Override
		public void start(ManagedObjectExecuteContext<None> context) throws Exception {
			context.addService(new ManagedObjectService<None>() {

				@Override
				public void startServicing(ManagedObjectServiceContext<None> serviceContext) throws Exception {
					// Nothing to start
				}

				@Override
				public void stopServicing() {
					throw MockManagedObjectSource.this.serviceFailure;
				}
			});
		}

		@Override
		public void stop() {
			this.isStopAttempted = true;
			throw this.stopFailure;
		}

		@Override
		protected ManagedObject getManagedObject() throws Throwable {
			return this;
		}

		@Override
		public Object getObject() throws Throwable {
			return this;
		}
	}

	/**
	 * Mock {@link Team}.
	 */
	private static class MockTeam implements Team {

		private volatile boolean isStarted = false;

		private volatile boolean isStopped = false;

		@Override
		public void startWorking() {
			this.isStarted = true;
		}

		@Override
		public void assignJob(Job job) throws Exception {
			job.run();
		}

		@Override
		public void stopWorking() {
			this.isStopped = true;
		}
	}

	/**
	 * Mock {@link OfficeFloorListener}.
	 */
	private static class MockListener implements OfficeFloorListener {

		private volatile int openedCount = 0;

		private volatile int closedCount = 0;

		@Override
		public void officeFloorOpened(OfficeFloorEvent event) throws Exception {
			this.openedCount++;
		}

		@Override
		public void officeFloorClosed(OfficeFloorEvent event) throws Exception {
			this.closedCount++;
		}
	}

	/**
	 * {@link ManagedFunctionFactory} that fails the open of the {@link OfficeFloor}.
	 */
	private static class FailOpenFunctionFactory
			implements ManagedFunctionFactory<None, None>, NameAwareManagedFunctionFactory<None, None> {

		private final RuntimeException failure = new RuntimeException("TEST OPEN");

		@Override
		public void setBoundFunctionName(String boundFunctionName) {
			throw this.failure;
		}

		@Override
		public ManagedFunction<None, None> createManagedFunction() throws Throwable {
			return (context) -> {
			};
		}
	}

}
