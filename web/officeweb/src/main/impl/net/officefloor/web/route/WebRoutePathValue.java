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

import net.officefloor.web.state.HttpArgument;

/**
 * <p>
 * Candidate value of a path parameter, being a section of the path.
 * <p>
 * The {@link HttpArgument} is only created (and the value decoded) once the
 * route is matched. This avoids the cost for candidate values of routes that
 * turn out not to match.
 * 
 * @author Daniel Sagenschneider
 */
public class WebRoutePathValue {

	/**
	 * Index into the path of the start of the value.
	 */
	public final int start;

	/**
	 * Index into the path of the end of the value (exclusive). Changed as each
	 * candidate value of the parameter is attempted.
	 */
	public int end;

	/**
	 * Value of the previous parameter in the path. <code>null</code> if first
	 * parameter.
	 */
	public final WebRoutePathValue next;

	/**
	 * Instantiate.
	 * 
	 * @param start Index into the path of the start of the value.
	 * @param next  Value of the previous parameter in the path. <code>null</code>
	 *              if first parameter.
	 */
	public WebRoutePathValue(int start, WebRoutePathValue next) {
		this.start = start;
		this.end = start;
		this.next = next;
	}

}
