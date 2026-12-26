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

package net.officefloor.frame.impl.execute.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.api.managedobject.source.ManagedObjectExecuteContext;
import net.officefloor.frame.api.managedobject.source.ManagedObjectService;
import net.officefloor.frame.api.managedobject.source.ManagedObjectServiceContext;
import net.officefloor.frame.impl.execute.service.SafeManagedObjectService.SafeServicer;

/**
 * Tests the {@link SafeManagedObjectService}.
 * 
 * @author Daniel Sagenschneider
 */
public class SafeManagedObjectServiceTest {

	/**
	 * Registered {@link ManagedObjectService}.
	 */
	private ManagedObjectService<None> service;

	/**
	 * {@link SafeManagedObjectService} to test.
	 */
	private final SafeManagedObjectService<None> safe = new SafeManagedObjectService<>(
			this.proxy(ManagedObjectExecuteContext.class));

	/**
	 * No flows.
	 */
	private static enum None {
	}

	/**
	 * Ensure servicing is not serialised: a second {@link SafeServicer} runs while
	 * the first is still servicing.
	 */
	@Test
	public void concurrentServicing() throws Exception {
		this.service.startServicing(this.proxy(ManagedObjectServiceContext.class));

		// First servicer blocks until the second is servicing
		CountDownLatch firstServicing = new CountDownLatch(1);
		CountDownLatch secondServicing = new CountDownLatch(1);
		CountDownLatch firstComplete = new CountDownLatch(1);
		boolean[] isSecondWhileFirst = new boolean[] { false };
		Thread first = new Thread(() -> {
			try {
				this.safe.service((context) -> {
					firstServicing.countDown();
					isSecondWhileFirst[0] = secondServicing.await(3, TimeUnit.SECONDS);
				});
			} catch (InterruptedException ex) {
				// not while first
			} finally {
				firstComplete.countDown();
			}
		});
		first.start();
		assertTrue(firstServicing.await(3, TimeUnit.SECONDS), "First should be servicing");

		// Undertake second servicing
		Thread second = new Thread(() -> {
			try {
				this.safe.service((context) -> secondServicing.countDown());
			} catch (InterruptedException ex) {
				// not serviced
			}
		});
		second.start();

		// Second should service while the first is servicing
		assertTrue(firstComplete.await(10, TimeUnit.SECONDS), "First should complete");
		assertTrue(isSecondWhileFirst[0], "Second should service while first servicing");
		second.join(10_000);
	}

	/**
	 * Ensure blocks servicing until started servicing.
	 */
	@Test
	public void waitsForStartServicing() throws Exception {
		CountDownLatch serviced = new CountDownLatch(1);
		Thread thread = new Thread(() -> {
			try {
				this.safe.service((context) -> serviced.countDown());
			} catch (InterruptedException ex) {
				// not serviced
			}
		});
		thread.start();
		assertFalse(serviced.await(100, TimeUnit.MILLISECONDS), "Should wait on start servicing");
		this.service.startServicing(this.proxy(ManagedObjectServiceContext.class));
		assertTrue(serviced.await(3, TimeUnit.SECONDS), "Should service once started");
	}

	/**
	 * Ensure no servicing once stopped.
	 */
	@Test
	public void notServiceOnceStopped() throws Exception {
		this.service.startServicing(this.proxy(ManagedObjectServiceContext.class));
		this.service.stopServicing();
		assertFalse(this.safe.service((context) -> {
			throw new IllegalStateException("Should not be serviced");
		}), "Should not service");
	}

	/**
	 * Creates proxy that captures the {@link ManagedObjectService}.
	 */
	@SuppressWarnings("unchecked")
	private <T> T proxy(Class<?> type) {
		return (T) Proxy.newProxyInstance(this.getClass().getClassLoader(), new Class[] { type },
				(proxy, method, args) -> {
					if ("addService".equals(method.getName())) {
						this.service = (ManagedObjectService<None>) args[0];
					}
					return null;
				});
	}

}
