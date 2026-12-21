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

package net.officefloor.web.route;

import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.function.ManagedFunctionContext;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * <p>
 * {@link WebRouteNode} for the parameter matching the rest of the path
 * (<code>{param+}</code>).
 * <p>
 * Unlike the {@link ParameterWebRouteNode}, the value may contain
 * <code>/</code>. It therefore always ends the route.
 * 
 * @author Daniel Sagenschneider
 */
public class RestOfPathWebRouteNode implements WebRouteNode {

	/**
	 * {@link LeafWebRouteNode}.
	 */
	private final LeafWebRouteNode leafNode;

	/**
	 * Instantiate.
	 * 
	 * @param leafNode {@link LeafWebRouteNode}.
	 */
	public RestOfPathWebRouteNode(LeafWebRouteNode leafNode) {
		this.leafNode = leafNode;
	}

	/*
	 * ======================== WebRouteNode ==================
	 */

	@Override
	public WebServicer handle(HttpMethod method, String path, int index, WebRoutePathValue headPathValue,
			ServerHttpConnection connection, ManagedFunctionContext<?, Indexed> context,
			WebRouteMatchState matchState) {

		// Capture starting position of parameter value
		final int parameterStart = index;

		// Rest of path is up to the query string or fragment
		int pathEnd = index;
		FOUND_END: while (pathEnd < path.length()) {
			switch (path.charAt(pathEnd)) {
			case '?':
			case '#':
				break FOUND_END;
			}
			pathEnd++;
		}

		// Ignore trailing '/' characters (but keep / when is all of the value)
		int parameterEnd = pathEnd - 1; // last index
		while ((parameterEnd > parameterStart) && (path.charAt(parameterEnd) == '/')) {
			parameterEnd--;
		}

		// Parameter value (+1 as exclusive)
		WebRoutePathValue pathValue = new WebRoutePathValue(parameterStart, headPathValue);
		pathValue.end = parameterEnd + 1;

		// Handle by leaf
		return this.leafNode.handle(method, path, pathEnd, pathValue, connection, context, matchState);
	}

}
