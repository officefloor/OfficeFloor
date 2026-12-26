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

package net.officefloor.web;

import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.function.ManagedFunctionContext;
import net.officefloor.frame.api.function.ManagedFunctionFactory;
import net.officefloor.frame.api.source.PrivateSource;
import net.officefloor.server.http.HttpRequestCookie;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.web.session.HttpSession;
import net.officefloor.web.state.HttpRequestState;
import net.officefloor.web.state.HttpRequestStateManagedObjectSource;

/**
 * {@link ManagedFunction} to handle the redirect.
 * 
 * @author Daniel Sagenschneider
 */
@PrivateSource
public class HttpHandleRedirectFunction
		implements ManagedFunctionFactory<HttpHandleRedirectFunction.HttpHandleRedirectDependencies, Indexed>,
		ManagedFunction<HttpHandleRedirectFunction.HttpHandleRedirectDependencies, Indexed> {

	/**
	 * Dependency keys.
	 */
	public static enum HttpHandleRedirectDependencies {
		/** Cookie dependency. */
		COOKIE,
		/** Server HTTP connection dependency. */
		SERVER_HTTP_CONNECTION,
		/** Request state dependency. */
		REQUEST_STATE,
		/** Session dependency. */
		SESSION
	}

	/**
	 * {@link HttpRouter}.
	 */
	private final HttpRouter router;

	/**
	 * Instantiate.
	 * 
	 * @param router {@link HttpRouter}.
	 */
	public HttpHandleRedirectFunction(HttpRouter router) {
		this.router = router;
	}

	/**
	 * ================= ManagedFunctionFactory ==================
	 */

	@Override
	public ManagedFunction<HttpHandleRedirectDependencies, Indexed> createManagedFunction() throws Throwable {
		return this;
	}

	/**
	 * ==================== ManagedFunction ======================
	 */

	@Override
	public void execute(ManagedFunctionContext<HttpHandleRedirectDependencies, Indexed> context) throws Throwable {

		// Obtain the dependencies
		HttpRequestCookie cookie = (HttpRequestCookie) context.getObject(HttpHandleRedirectDependencies.COOKIE);
		ServerHttpConnection connection = (ServerHttpConnection) context
				.getObject(HttpHandleRedirectDependencies.SERVER_HTTP_CONNECTION);
		HttpRequestState requestState = (HttpRequestState) context
				.getObject(HttpHandleRedirectDependencies.REQUEST_STATE);
		HttpSession session = (HttpSession) context.getObject(HttpHandleRedirectDependencies.SESSION);

		// Obtain the serialised state (ensuring the intended state)
		SerialisedRequestState serialisable = (SerialisedRequestState) session
				.getAttribute(HttpRedirectFunction.SESSION_ATTRIBUTE_REDIRECT_MOMENTO);
		if ((serialisable != null) && (String.valueOf(serialisable.identifier).equals(cookie.getValue()))) {

			// Re-instate the request state
			HttpRequestStateManagedObjectSource.importHttpRequestState(serialisable.momento, requestState);

			// State is only for the redirect, so remove (not applying to further requests)
			session.removeAttribute(HttpRedirectFunction.SESSION_ATTRIBUTE_REDIRECT_MOMENTO);
			if (serialisable.cookiePath != null) {
				connection.getResponse().getCookies().setCookie(HttpRedirectFunction.REDIRECT_COOKIE_NAME, "",
						(expire) -> expire.setPath(serialisable.cookiePath).setSecure(serialisable.isCookieSecure)
								.setHttpOnly(true).setMaxAge(0));
			}
		}

		// No state for the cookie (such as session expired), so request is serviced as is

		// Undertake routing (with re-instated request state)
		context.setNextFunctionArgument(this.router.route(connection, context));
	}

}
