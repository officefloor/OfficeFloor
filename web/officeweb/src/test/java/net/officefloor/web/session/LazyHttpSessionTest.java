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


package net.officefloor.web.session;

import java.io.Serializable;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;

import net.officefloor.server.http.mock.MockHttpResponse;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.server.http.mock.MockServerHttpConnection;
import net.officefloor.web.session.spi.HttpSessionIdGenerator;
import net.officefloor.web.session.spi.HttpSessionStore;

/**
 * Ensures the {@link HttpSession} is only created within the
 * {@link HttpSessionStore} (and its cookie sent) once it is required to keep
 * state.
 * 
 * @author Daniel Sagenschneider
 */
public class LazyHttpSessionTest extends AbstractHttpSessionManagedObjectTestCase {

	/**
	 * Session Id value.
	 */
	private static final String SESSION_ID = "SESSION_ID";

	/**
	 * Expire time.
	 */
	private static final Instant EXPIRE_TIME = MOCK_CURRENT_TIME.plus(1000, ChronoUnit.SECONDS);

	/**
	 * {@link MockServerHttpConnection}.
	 */
	private MockServerHttpConnection connection = MockHttpServer.mockConnection();

	/**
	 * Ensure only reading the {@link HttpSession} does not create it (no
	 * {@link HttpSessionIdGenerator} nor {@link HttpSessionStore} operation and no
	 * cookie).
	 */
	public void testReadDoesNotCreate() throws Throwable {
		this.replayMockObjects();
		HttpSession session = this.loadSession();

		// Read (and remove what is not there)
		assertNull("Should be no attribute", session.getAttribute("name"));
		assertFalse("Should be no attribute names", session.getAttributeNames().hasNext());
		session.removeAttribute("name");
		assertTrue("Should be new", session.isNew());
		assertEquals("Incorrect token name", SESSION_ID_COOKIE_NAME, session.getTokenName());

		// Nothing to store nor invalidate
		HttpSessionAdministration admin = session.getHttpSessionAdministration();
		admin.store();
		assertTrue("Nothing to store", admin.isOperationComplete());
		admin.invalidate(false);
		assertTrue("Nothing to invalidate", admin.isOperationComplete());

		// Ensure not created
		this.verifyOperations();
		assertEquals("Should be no session cookie", 0, this.connection.send(null).getCookies().size());
	}

	/**
	 * Ensure a Session Id not within the {@link HttpSessionStore} (such as
	 * expired) does not create a {@link HttpSession}.
	 */
	public void testNotAvailableDoesNotCreate() throws Throwable {
		this.connection = MockHttpServer
				.mockConnection(MockHttpServer.mockRequest().cookie(SESSION_ID_COOKIE_NAME, "Not available"));
		this.record_retrieve_sessionNotAvailable();
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		assertNull("Should be no attribute", session.getAttribute("name"));
		this.verifyOperations();
		assertEquals("Should be no session cookie", 0, this.connection.send(null).getCookies().size());
	}

	/**
	 * Ensure setting an attribute creates the {@link HttpSession}.
	 */
	public void testSetAttributeCreates() throws Throwable {
		Map<String, Serializable> stored = new HashMap<>();
		this.record_generate_setSessionId(SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, EXPIRE_TIME, stored);
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		assertFalse("Should not yet be session cookie", this.connection.getResponse().getCookies().iterator().hasNext());

		// Keep state
		session.setAttribute("name", "value");

		// Ensure created (with the attribute within the store)
		this.verifyOperations();
		assertEquals("Attribute should be within store", "value", stored.get("name"));
		assertEquals("Incorrect attribute", "value", session.getAttribute("name"));
		assertEquals("Incorrect session id", SESSION_ID, session.getSessionId());
		assertEquals("Incorrect creation time", MOCK_CURRENT_TIME, session.getCreationTime());
		assertTrue("Should be new", session.isNew());
		this.assertSessionCookie();
	}

	/**
	 * Ensure requiring the Session Id creates the {@link HttpSession}.
	 */
	public void testSessionIdCreates() throws Throwable {
		this.record_generate_setSessionId(SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, EXPIRE_TIME, new HashMap<>());
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		assertEquals("Incorrect session id", SESSION_ID, session.getSessionId());
		this.verifyOperations();
		this.assertSessionCookie();
	}

	/**
	 * Ensure attributes set while the {@link HttpSession} is being created are
	 * kept.
	 */
	public void testSetAttributeWithDelayInCreation() throws Throwable {
		Map<String, Serializable> stored = new HashMap<>();
		this.record_delay(); // generating session id
		this.asynchronousContext.start(null);
		this.record_delay(); // creating within store
		this.asynchronousContext.complete(null);
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		HttpSessionAdministration admin = session.getHttpSessionAdministration();
		assertTrue("Should be available without session", admin.isOperationComplete());

		// Keep state (triggering create that is delayed)
		session.setAttribute("one", "1");
		assertFalse("Should be waiting on creation", admin.isOperationComplete());
		session.setAttribute("two", "2");
		assertEquals("Should have attribute while creating", "1", session.getAttribute("one"));

		// Session Id not available until created
		try {
			session.getSessionId();
			fail("Should not be successful");
		} catch (StoringSessionHttpException ex) {
			// Correct, as still creating
		}

		// Complete creation
		this.freshHttpSession.setSessionId(SESSION_ID);
		this.createOperation.sessionCreated(MOCK_CURRENT_TIME, EXPIRE_TIME, stored);

		// Ensure created with the attributes
		this.verifyOperations();
		assertTrue("Should be created", admin.isOperationComplete());
		assertEquals("Incorrect session id", SESSION_ID, session.getSessionId());
		assertEquals("Attribute should be within store", "1", stored.get("one"));
		assertEquals("Attribute should be within store", "2", stored.get("two"));
		this.assertSessionCookie();
	}

	/**
	 * Ensure failure in creating is reported on setting the attribute.
	 */
	public void testSetAttributeFailsToCreate() throws Throwable {
		final Exception failure = new Exception("TEST");
		this.record_generate_setSessionId(SESSION_ID);
		this.record_create_failedToCreateSession(failure);
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		try {
			session.setAttribute("name", "value");
			fail("Should not be successful");
		} catch (InvalidatedSessionHttpException ex) {
			assertSame("Incorrect cause", failure, ex.getCause());
		}
		this.verifyOperations();
		assertEquals("Should be no session cookie", 0, this.connection.send(null).getCookies().size());
	}

	/**
	 * Ensure the session cookie is only sent over secure connections when
	 * created over a secure connection.
	 */
	public void testSecureSessionCookie() throws Throwable {
		this.connection = MockHttpServer.mockConnection(MockHttpServer.mockRequest().secure(true));
		this.record_generate_setSessionId(SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, EXPIRE_TIME, new HashMap<>());
		this.replayMockObjects();
		this.loadSession().setAttribute("name", "value");
		this.verifyOperations();
		this.connection.send(null)
				.assertCookie(sessionCookie(SESSION_ID_COOKIE_NAME, SESSION_ID, EXPIRE_TIME, true));
	}

	/**
	 * Loads the {@link HttpSession}.
	 * 
	 * @return {@link HttpSession}.
	 */
	private HttpSession loadSession() throws Throwable {
		return (HttpSession) this.createHttpSessionManagedObject(this.connection).getObject();
	}

	/**
	 * Asserts the session cookie is sent.
	 */
	private void assertSessionCookie() {
		MockHttpResponse response = this.connection.send(null);
		response.assertCookie(
				AbstractHttpSessionManagedObjectTestCase.sessionCookie(SESSION_ID_COOKIE_NAME, SESSION_ID, EXPIRE_TIME, false));
	}

}
