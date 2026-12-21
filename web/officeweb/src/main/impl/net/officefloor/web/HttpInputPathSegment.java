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

/**
 * Segment of the {@link HttpInputPath}.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpInputPathSegment {

	/**
	 * Types of {@link HttpInputPathSegment}.
	 */
	public static enum HttpInputPathSegmentEnum {
		/** Static path segment. */
		STATIC,
		/** Parameter path segment. */
		PARAMETER
	}

	/**
	 * {@link HttpInputPathSegmentEnum}.
	 */
	public final HttpInputPathSegmentEnum type;

	/**
	 * Static path or parameter name.
	 */
	public final String value;

	/**
	 * Indicates if {@link HttpInputPathSegmentEnum#PARAMETER} that matches the rest
	 * of the path (rather than the one segment of the path).
	 */
	public final boolean isRestOfPath;

	/**
	 * Next {@link HttpInputPathSegment}.
	 */
	public HttpInputPathSegment next = null;

	/**
	 * Instantiate.
	 * 
	 * @param type  {@link HttpInputPathSegmentEnum}.
	 * @param value Value for the {@link HttpInputPathSegment}.
	 */
	public HttpInputPathSegment(HttpInputPathSegmentEnum type, String value) {
		this(type, value, false);
	}

	/**
	 * Instantiate.
	 * 
	 * @param type         {@link HttpInputPathSegmentEnum}.
	 * @param value        Value for the {@link HttpInputPathSegment}.
	 * @param isRestOfPath Indicates if parameter matching the rest of the path.
	 */
	public HttpInputPathSegment(HttpInputPathSegmentEnum type, String value, boolean isRestOfPath) {
		this.type = type;
		this.value = value;
		this.isRestOfPath = isRestOfPath;
	}

}
