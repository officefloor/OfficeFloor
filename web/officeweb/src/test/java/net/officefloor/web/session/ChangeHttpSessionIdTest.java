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

import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.server.http.mock.MockServerHttpConnection;
import net.officefloor.web.session.spi.HttpSessionStore;

/**
 * Ensures can change the Session Id of the {@link HttpSession}, keeping its
 * state.
 * 
 * @author Daniel Sagenschneider
 */
public class ChangeHttpSessionIdTest extends AbstractHttpSessionManagedObjectTestCase {

	/**
	 * Session Id before the change.
	 */
	private static final String OLD_SESSION_ID = "OLD_SESSION_ID";

	/**
	 * Session Id after the change.
	 */
	private static final String NEW_SESSION_ID = "NEW_SESSION_ID";

	/**
	 * Creation time of the {@link HttpSession}.
	 */
	private static final Instant CREATION_TIME = MOCK_CURRENT_TIME.minus(500, ChronoUnit.SECONDS);

	/**
	 * Expire time of the {@link HttpSession}.
	 */
	private static final Instant EXPIRE_TIME = MOCK_CURRENT_TIME.plus(1000, ChronoUnit.SECONDS);

	/**
	 * Expire time provided by the {@link HttpSessionStore} on creating.
	 */
	private static final Instant STORE_EXPIRE_TIME = MOCK_CURRENT_TIME.plus(2000, ChronoUnit.SECONDS);

	/**
	 * {@link MockServerHttpConnection} with the Session Id.
	 */
	private MockServerHttpConnection connection = MockHttpServer
			.mockConnection(MockHttpServer.mockRequest().cookie(SESSION_ID_COOKIE_NAME, OLD_SESSION_ID));

	/**
	 * Attributes of the new {@link HttpSession} within the
	 * {@link HttpSessionStore}.
	 */
	private final Map<String, Serializable> newStored = new HashMap<>();

	/**
	 * Ensure can change the Session Id, keeping the state.
	 */
	public void testChangeSessionId() throws Throwable {
		this.record_retrieve_sessionRetrieved(CREATION_TIME, EXPIRE_TIME, this.existingAttributes());
		this.record_invalidate_sessionInvalidated();
		this.record_generate_setSessionId(NEW_SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, STORE_EXPIRE_TIME, this.newStored);
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		assertEquals("Incorrect session id before change", OLD_SESSION_ID, session.getSessionId());

		// Change the session id
		HttpSessionAdministration admin = session.getHttpSessionAdministration();
		admin.changeSessionId();
		assertTrue("Should be changed", admin.isOperationComplete());

		// Ensure changed, keeping state
		this.verifyOperations();
		this.assertChanged(session);
	}

	/**
	 * Ensure the {@link HttpSession} is still usable after the change.
	 */
	public void testUseAfterChange() throws Throwable {
		this.record_retrieve_sessionRetrieved(CREATION_TIME, EXPIRE_TIME, this.existingAttributes());
		this.record_invalidate_sessionInvalidated();
		this.record_generate_setSessionId(NEW_SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, STORE_EXPIRE_TIME, this.newStored);
		this.replayMockObjects();
		HttpSession session = this.loadSession();
		session.getHttpSessionAdministration().changeSessionId();

		// Ensure can use
		session.setAttribute("another", "added");
		session.removeAttribute("name");
		this.verifyOperations();
		assertEquals("Attribute should be within store", "added", this.newStored.get("another"));
		assertNull("Attribute should be removed from store", this.newStored.get("name"));
	}

	/**
	 * Ensure nothing to change if the {@link HttpSession} is not yet created (it
	 * is provided a new Session Id on being created).
	 */
	public void testNotCreatedDoesNothing() throws Throwable {
		this.connection = MockHttpServer.mockConnection();
		this.replayMockObjects();
		HttpSession session = this.loadSession();

		// Nothing to change
		HttpSessionAdministration admin = session.getHttpSessionAdministration();
		admin.changeSessionId();
		assertTrue("Nothing to change", admin.isOperationComplete());
		this.verifyOperations();
		assertEquals("Should be no session cookie", 0, this.connection.send(null).getCookies().size());
	}

	/**
	 * Ensure handle delay in the {@link HttpSessionStore} on changing.
	 */
	public void testDelayChangingSessionId() throws Throwable {
		this.record_retrieve_sessionRetrieved(CREATION_TIME, EXPIRE_TIME, this.existingAttributes());
		this.record_delay(); // invalidating previous session
		this.asynchronousContext.start(null);
		this.record_generate_setSessionId(NEW_SESSION_ID);
		this.record_create_sessionCreated(MOCK_CURRENT_TIME, STORE_EXPIRE_TIME, this.newStored);
		this.asynchronousContext.complete(null);
		this.replayMockObjects();
		HttpSession session = this.loadSession();

		// Change the session id
		HttpSessionAdministration admin = session.getHttpSessionAdministration();
		admin.changeSessionId();
		assertFalse("Should be waiting on store", admin.isOperationComplete());
		try {
			session.getAttribute("name");
			fail("Should not be able to use session while changing");
		} catch (InvalidatedSessionHttpException ex) {
			// Not available while changing
		}

		// Complete the invalidate
		this.invalidateOperation.sessionInvalidated();
		assertTrue("Should be changed", admin.isOperationComplete());
		this.verifyOperations();
		this.assertChanged(session);
	}

	/**
	 * Ensure failure to change is propagated.
	 */
	public void testFailChangingSessionId() throws Throwable {
		final Exception failure = new Exception("TEST");
		this.record_retrieve_sessionRetrieved(CREATION_TIME, EXPIRE_TIME, this.existingAttributes());
		this.record_invalidate_failedToInvalidateSession(failure);
		this.replayMockObjects();
		HttpSession session = this.loadSession();

		// Change the session id
		try {
			session.getHttpSessionAdministration().changeSessionId();
			fail("Should not be successful");
		} catch (Exception ex) {
			assertSame("Incorrect failure", failure, ex);
		}
		this.verifyOperations();
	}

	/**
	 * Creates the attributes of the existing {@link HttpSession}.
	 */
	private Map<String, Serializable> existingAttributes() {
		Map<String, Serializable> attributes = new HashMap<>();
		attributes.put("name", "value");
		return attributes;
	}

	/**
	 * Loads the {@link HttpSession}.
	 */
	private HttpSession loadSession() throws Throwable {
		return (HttpSession) this.createHttpSessionManagedObject(this.connection).getObject();
	}

	/**
	 * Asserts the Session Id changed, keeping the state.
	 */
	private void assertChanged(HttpSession session) {
		assertEquals("Incorrect session id", NEW_SESSION_ID, session.getSessionId());
		assertEquals("Should keep attribute", "value", session.getAttribute("name"));
		assertEquals("Attribute should be within store for new session", "value", this.newStored.get("name"));
		assertEquals("Should keep creation time", CREATION_TIME, session.getCreationTime());
		assertEquals("Should keep expire time", EXPIRE_TIME, session.getExpireTime());
		assertFalse("Should not be new", session.isNew());
		this.connection.send(null).assertCookie(AbstractHttpSessionManagedObjectTestCase
				.sessionCookie(SESSION_ID_COOKIE_NAME, NEW_SESSION_ID, EXPIRE_TIME, false));
	}

}
