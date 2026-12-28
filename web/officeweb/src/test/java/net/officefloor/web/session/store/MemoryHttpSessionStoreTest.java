/*-
 * #%L
 * Web Plug-in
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


package net.officefloor.web.session.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.officefloor.web.session.HttpSession;
import net.officefloor.web.session.spi.CreateHttpSessionOperation;
import net.officefloor.web.session.spi.HttpSessionStore;
import net.officefloor.web.session.spi.InvalidateHttpSessionOperation;
import net.officefloor.web.session.spi.RetrieveHttpSessionOperation;
import net.officefloor.web.session.spi.StoreHttpSessionOperation;

/**
 * Tests the {@link MemoryHttpSessionStore} does not keep (nor bring back)
 * {@link HttpSession} instances that are expired or invalidated, and that the
 * attributes are safe to be used by concurrent requests.
 * 
 * @author Daniel Sagenschneider
 */
public class MemoryHttpSessionStoreTest {

	/**
	 * Session Id.
	 */
	private static final String SESSION_ID = "SESSION_ID";

	/**
	 * Maximum idle time in seconds.
	 */
	private static final int MAX_IDLE_TIME = 10;

	/**
	 * Current time.
	 */
	private Instant currentTime = Instant.now();

	/**
	 * {@link MemoryHttpSessionStore} to test.
	 */
	private final HttpSessionStore store = new MemoryHttpSessionStore(new Clock() {

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Instant instant() {
			return MemoryHttpSessionStoreTest.this.currentTime;
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("GMT");
		}
	}, MAX_IDLE_TIME);

	/**
	 * Ensure able to retrieve before expired.
	 */
	@Test
	public void retrieveBeforeExpired() {
		Operation create = this.create();
		create.attributes.put("name", "value");
		this.currentTime = this.currentTime.plus(MAX_IDLE_TIME - 1, ChronoUnit.SECONDS);
		Operation retrieve = this.retrieve();
		assertTrue(retrieve.isSuccessful, "Should retrieve");
		assertEquals("value", retrieve.attributes.get("name"), "Incorrect attributes");
	}

	/**
	 * Ensure expired {@link HttpSession} is not retrieved (even if yet to be
	 * removed).
	 */
	@Test
	public void notRetrieveExpired() {
		this.create();
		this.currentTime = this.currentTime.plus(MAX_IDLE_TIME + 1, ChronoUnit.SECONDS);
		Operation retrieve = this.retrieve();
		assertTrue(retrieve.isNotAvailable, "Expired session should not be available");

		// Ensure also not brought back by retrieving
		assertTrue(this.retrieve().isNotAvailable, "Expired session should stay not available");
	}

	/**
	 * Ensure storing does not bring back the invalidated {@link HttpSession} (such
	 * as logout by another request).
	 */
	@Test
	public void storeDoesNotBringBackInvalidated() {
		Operation create = this.create();

		// Invalidate
		Operation invalidate = new Operation();
		this.store.invalidateHttpSession(invalidate);
		assertTrue(invalidate.isSuccessful, "Should invalidate");

		// Store (by request that was using the session)
		Operation store = new Operation();
		store.creationTime = create.creationTime;
		store.expireTime = create.expireTime;
		store.attributes = create.attributes;
		this.store.storeHttpSession(store);
		assertFalse(store.isSuccessful, "Should not store invalidated session");
		assertNotNull(store.failure, "Should indicate not stored");

		// Ensure not available
		assertTrue(this.retrieve().isNotAvailable, "Invalidated session should not be available");
	}

	/**
	 * Ensure storing does not bring back the expired {@link HttpSession}.
	 */
	@Test
	public void storeDoesNotBringBackExpired() {
		Operation create = this.create();
		this.currentTime = this.currentTime.plus(MAX_IDLE_TIME + 1, ChronoUnit.SECONDS);
		Operation store = new Operation();
		store.creationTime = create.creationTime;
		store.expireTime = this.currentTime.plus(MAX_IDLE_TIME, ChronoUnit.SECONDS);
		store.attributes = create.attributes;
		this.store.storeHttpSession(store);
		assertFalse(store.isSuccessful, "Should not store expired session");
		assertNotNull(store.failure, "Should indicate not stored");
		assertTrue(this.retrieve().isNotAvailable, "Expired session should not be available");
	}

	/**
	 * Ensure the attributes are able to be used by concurrent requests.
	 */
	@Test
	public void attributesUsedConcurrently() throws Exception {
		Map<String, Serializable> attributes = this.create().attributes;
		assertSame(attributes, this.retrieve().attributes, "Requests share the attributes");

		// Concurrently add attributes
		final int threadCount = 4;
		final int attributeCount = 50000;
		Thread[] threads = new Thread[threadCount];
		Throwable[] failure = new Throwable[1];
		for (int t = 0; t < threadCount; t++) {
			final String prefix = t + "-";
			threads[t] = new Thread(() -> {
				try {
					for (int i = 0; i < attributeCount; i++) {
						attributes.put(prefix + i, i);
					}
				} catch (Throwable ex) {
					failure[0] = ex;
				}
			});
		}
		for (Thread thread : threads) {
			thread.start();
		}
		for (Thread thread : threads) {
			thread.join();
		}
		assertNull(failure[0], "Should be no failure");
		assertEquals(threadCount * attributeCount, attributes.size(), "Should have all attributes");
	}

	private static void assertSame(Object expected, Object actual, String message) {
		org.junit.jupiter.api.Assertions.assertSame(expected, actual, message);
	}

	/**
	 * Creates the {@link HttpSession}.
	 */
	private Operation create() {
		Operation create = new Operation();
		this.store.createHttpSession(create);
		assertTrue(create.isSuccessful, "Should create");
		return create;
	}

	/**
	 * Retrieves the {@link HttpSession}.
	 */
	private Operation retrieve() {
		Operation retrieve = new Operation();
		this.store.retrieveHttpSession(retrieve);
		return retrieve;
	}

	/**
	 * Operation on the {@link HttpSessionStore}.
	 */
	private static class Operation implements CreateHttpSessionOperation, RetrieveHttpSessionOperation,
			StoreHttpSessionOperation, InvalidateHttpSessionOperation {

		private boolean isSuccessful = false;

		private boolean isNotAvailable = false;

		private Throwable failure = null;

		private Instant creationTime;

		private Instant expireTime;

		private Map<String, Serializable> attributes;

		private void loaded(Instant creationTime, Instant expireTime, Map<String, Serializable> attributes) {
			this.isSuccessful = true;
			this.creationTime = creationTime;
			this.expireTime = expireTime;
			this.attributes = attributes;
		}

		@Override
		public String getSessionId() {
			return SESSION_ID;
		}

		@Override
		public void sessionCreated(Instant creationTime, Instant expireTime, Map<String, Serializable> attributes) {
			this.loaded(creationTime, expireTime, attributes);
		}

		@Override
		public void sessionIdCollision() {
			this.failure = new Exception("collision");
		}

		@Override
		public void failedToCreateSession(Throwable cause) {
			this.failure = cause;
		}

		@Override
		public void sessionRetrieved(Instant creationTime, Instant expireTime, Map<String, Serializable> attributes) {
			this.loaded(creationTime, expireTime, attributes);
		}

		@Override
		public void sessionNotAvailable() {
			this.isNotAvailable = true;
		}

		@Override
		public void failedToRetreiveSession(Throwable cause) {
			this.failure = cause;
		}

		@Override
		public Instant getCreationTime() {
			return this.creationTime;
		}

		@Override
		public Instant getExpireTime() {
			return this.expireTime;
		}

		@Override
		public Map<String, Serializable> getAttributes() {
			return this.attributes;
		}

		@Override
		public void sessionStored() {
			this.isSuccessful = true;
		}

		@Override
		public void failedToStoreSession(Throwable cause) {
			this.failure = cause;
		}

		@Override
		public void sessionInvalidated() {
			this.isSuccessful = true;
		}

		@Override
		public void failedToInvalidateSession(Throwable cause) {
			this.failure = cause;
		}
	}

}
