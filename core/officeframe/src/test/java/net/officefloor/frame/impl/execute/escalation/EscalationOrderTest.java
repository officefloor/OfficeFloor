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

package net.officefloor.frame.impl.execute.escalation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.function.BiConsumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.api.build.OfficeBuilder;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.manage.Office;
import net.officefloor.frame.internal.structure.EscalationFlow;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

/**
 * Ensures the most specific {@link EscalationFlow} handles the failure,
 * whatever the order the {@link EscalationFlow} instances are configured.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class EscalationOrderTest {

	private final ConstructTestSupport construct = new ConstructTestSupport();

	/**
	 * Ensure most specific {@link EscalationFlow} of the {@link ManagedFunction}.
	 */
	@Test
	public void function_mostSpecific() throws Exception {
		this.doTest(false, new FileNotFoundException("TEST"), "handleFileNotFound");
	}

	/**
	 * Ensure {@link EscalationFlow} of the {@link ManagedFunction} for super type.
	 */
	@Test
	public void function_superType() throws Exception {
		this.doTest(false, new IOException("TEST"), "handleIo");
	}

	/**
	 * Ensure {@link EscalationFlow} of the {@link ManagedFunction} for unrelated
	 * type.
	 */
	@Test
	public void function_unrelatedType() throws Exception {
		this.doTest(false, new IllegalStateException("TEST"), "handleException");
	}

	/**
	 * Ensure most generic {@link EscalationFlow} of the {@link ManagedFunction}.
	 */
	@Test
	public void function_mostGeneric() throws Exception {
		this.doTest(false, new Error("TEST"), "handleThrowable");
	}

	/**
	 * Ensure most specific {@link EscalationFlow} of the {@link Office}.
	 */
	@Test
	public void office_mostSpecific() throws Exception {
		this.doTest(true, new FileNotFoundException("TEST"), "handleFileNotFound");
	}

	/**
	 * Ensure {@link EscalationFlow} of the {@link Office} for super type.
	 */
	@Test
	public void office_superType() throws Exception {
		this.doTest(true, new IOException("TEST"), "handleIo");
	}

	/**
	 * Ensure {@link EscalationFlow} of the {@link Office} for unrelated type.
	 */
	@Test
	public void office_unrelatedType() throws Exception {
		this.doTest(true, new IllegalStateException("TEST"), "handleException");
	}

	/**
	 * Ensure most generic {@link EscalationFlow} of the {@link Office}.
	 */
	@Test
	public void office_mostGeneric() throws Exception {
		this.doTest(true, new Error("TEST"), "handleThrowable");
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param isOffice        <code>true</code> to configure the
	 *                        {@link EscalationFlow} instances on the
	 *                        {@link Office}, otherwise the {@link ManagedFunction}.
	 * @param failure         Failure of the {@link ManagedFunction}.
	 * @param expectedHandler Name of the expected handling
	 *                        {@link ManagedFunction}.
	 */
	private void doTest(boolean isOffice, Throwable failure, String expectedHandler) throws Exception {

		// Construct the function
		TestWork work = new TestWork(failure);
		ReflectiveFunctionBuilder task = this.construct.constructFunction(work, "task");

		// Configure the escalations (most generic first)
		OfficeBuilder officeBuilder = this.construct.getOfficeBuilder();
		BiConsumer<Class<? extends Throwable>, String> addEscalation = (type, handler) -> {
			if (isOffice) {
				officeBuilder.addEscalation(type, handler);
			} else {
				task.getBuilder().addEscalation(type, handler);
			}
			this.construct.constructFunction(work, handler).buildParameter();
		};
		addEscalation.accept(Throwable.class, "handleThrowable");
		addEscalation.accept(Exception.class, "handleException");
		addEscalation.accept(IOException.class, "handleIo");
		addEscalation.accept(FileNotFoundException.class, "handleFileNotFound");

		// Invoke the function
		this.construct.invokeFunction("task", null);

		// Ensure handled by the most specific
		assertEquals(expectedHandler, work.handler, "Incorrect handler");
		assertSame(failure, work.handledFailure, "Incorrect handled failure");
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private final Throwable failure;

		private volatile String handler = null;

		private volatile Throwable handledFailure = null;

		private TestWork(Throwable failure) {
			this.failure = failure;
		}

		public void task() throws Throwable {
			throw this.failure;
		}

		public void handleThrowable(Throwable failure) {
			this.handled("handleThrowable", failure);
		}

		public void handleException(Exception failure) {
			this.handled("handleException", failure);
		}

		public void handleIo(IOException failure) {
			this.handled("handleIo", failure);
		}

		public void handleFileNotFound(FileNotFoundException failure) {
			this.handled("handleFileNotFound", failure);
		}

		private void handled(String handler, Throwable failure) {
			assertEquals(null, this.handler, "Should only be handled once");
			this.handler = handler;
			this.handledFailure = failure;
		}
	}

}
