/*-
 * #%L
 * Web Security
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

package net.officefloor.web.security.impl;

import java.io.Serializable;

import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.function.ManagedFunctionContext;
import net.officefloor.frame.api.function.StaticManagedFunction;
import net.officefloor.frame.internal.structure.Flow;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.web.accept.AcceptNegotiator;
import net.officefloor.web.security.AuthenticationRequiredException;
import net.officefloor.web.session.HttpSession;
import net.officefloor.web.spi.security.HttpSecurity;
import net.officefloor.web.state.HttpRequestState;
import net.officefloor.web.state.HttpRequestStateManagedObjectSource;

/**
 * {@link ManagedFunction} to handle the
 * {@link AuthenticationRequiredException}.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleAuthenticationRequiredFunction
		extends StaticManagedFunction<HandleAuthenticationRequiredFunction.Dependencies, Indexed> {

	/**
	 * {@link HttpSession} attribute for the challenge request state.
	 */
	public static final String ATTRIBUTE_CHALLENGE_REQUEST_MOMENTO = "CHALLENGE_REQUEST_MOMENTO";

	/**
	 * Dependency keys.
	 */
	public static enum Dependencies {
		/** Authentication required exception dependency. */
		AUTHENTICATION_REQUIRED_EXCEPTION,
		/** Server HTTP connection dependency. */
		SERVER_HTTP_CONNECTION,
		/** HTTP session dependency. */
		HTTP_SESSION,
		/** Request state dependency. */
		REQUEST_STATE
	}

	/**
	 * {@link Flow} indexes when only the one {@link HttpSecurity}.
	 */
	private static final int[] ONLY_SECURITY = new int[] { 0 };

	/**
	 * {@link HttpSecurity} name to {@link Flow} index (by array index).
	 */
	private final String[] httpSecurityNameToFlowIndex;

	/**
	 * Indicates by {@link Flow} index whether the {@link HttpSecurity} may
	 * continue the request after login within the application (so the request
	 * is to be saved).
	 */
	private final boolean[] isContinueAfterLogin;

	/**
	 * Challenge {@link AcceptNegotiator}.
	 */
	private final AcceptNegotiator<int[]> challengeNegotiator;

	/**
	 * Instantiate.
	 * 
	 * @param httpSecurityNameToFlowIndex {@link HttpSecurity} name to {@link Flow}
	 *                                    index (by array index).
	 * @param isContinueAfterLogin        Indicates by {@link Flow} index whether
	 *                                    the {@link HttpSecurity} may continue the
	 *                                    request after login within the
	 *                                    application.
	 * @param challengeNegotiator         Challenge {@link AcceptNegotiator}.
	 */
	public HandleAuthenticationRequiredFunction(String[] httpSecurityNameToFlowIndex, boolean[] isContinueAfterLogin,
			AcceptNegotiator<int[]> challengeNegotiator) {
		this.httpSecurityNameToFlowIndex = httpSecurityNameToFlowIndex;
		this.isContinueAfterLogin = isContinueAfterLogin;
		this.challengeNegotiator = challengeNegotiator;
	}

	/*
	 * ================== ManagedFunction ====================
	 */

	@Override
	public void execute(ManagedFunctionContext<Dependencies, Indexed> context) throws Throwable {

		// Obtain the dependencies
		AuthenticationRequiredException exception = (AuthenticationRequiredException) context
				.getObject(Dependencies.AUTHENTICATION_REQUIRED_EXCEPTION);
		ServerHttpConnection connection = (ServerHttpConnection) context.getObject(Dependencies.SERVER_HTTP_CONNECTION);
		HttpSession session = (HttpSession) context.getObject(Dependencies.HTTP_SESSION);
		HttpRequestState requestState = (HttpRequestState) context.getObject(Dependencies.REQUEST_STATE);

		// Determine the securities to challenge
		int[] flowIndexes;
		String requiredHttpSecurityName = exception.getRequiredHttpSecurityName();
		if (requiredHttpSecurityName != null) {

			// Obtain the required security
			int flowIndex = -1;
			for (int i = 0; i < this.httpSecurityNameToFlowIndex.length; i++) {
				if (requiredHttpSecurityName.equals(this.httpSecurityNameToFlowIndex[i])) {
					flowIndex = i;
				}
			}

			// Ensure have the security
			if (flowIndex < 0) {
				throw new HttpException(HttpStatus.INTERNAL_SERVER_ERROR, null,
						"No " + HttpSecurity.class.getSimpleName() + " configured for name '" + requiredHttpSecurityName
								+ "'");
			}
			flowIndexes = new int[] { flowIndex };

		} else if (this.httpSecurityNameToFlowIndex.length == 1) {
			// The only security
			flowIndexes = ONLY_SECURITY;

		} else {
			// Obtain the negotiated challenges
			int[][] negotiatedFlowIndexes = this.challengeNegotiator.getHandler(connection.getRequest());
			if (negotiatedFlowIndexes == null) {
				throw new HttpException(HttpStatus.INTERNAL_SERVER_ERROR, null,
						"No " + HttpSecurity.class.getSimpleName() + " available in accept negotiation");
			}
			flowIndexes = negotiatedFlowIndexes[0]; // always one
		}

		// Save the connection and request state, should a security continue the
		// request after login. (Not saved otherwise, as creates a session for each
		// request without credentials.)
		boolean isSaveRequest = false;
		for (int i = 0; i < flowIndexes.length; i++) {
			if (this.isContinueAfterLogin[flowIndexes[i]]) {
				isSaveRequest = true;
			}
		}
		if (isSaveRequest) {
			Serializable challengeMomento = session.getAttribute(ATTRIBUTE_CHALLENGE_REQUEST_MOMENTO);
			if (challengeMomento == null) {
				Serializable connectionMomento = connection.exportState();
				Serializable requestStateMomento = HttpRequestStateManagedObjectSource
						.exportHttpRequestState(requestState);
				session.setAttribute(ATTRIBUTE_CHALLENGE_REQUEST_MOMENTO,
						new ChallengeMomento(connectionMomento, requestStateMomento));
			}
		}

		// Trigger the challenge flows
		for (int i = 0; i < flowIndexes.length; i++) {
			context.doFlow(flowIndexes[i], null, null);
		}

		// Lastly, trigger sending challenge after challenges
		context.doFlow(HandleAuthenticationRequiredFunction.this.httpSecurityNameToFlowIndex.length, null, null);
	}

}
