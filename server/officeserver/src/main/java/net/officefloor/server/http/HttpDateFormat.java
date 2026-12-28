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


package net.officefloor.server.http;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Format of a date within HTTP (<code>Date</code> {@link HttpHeader},
 * <code>Expires</code> of a cookie).
 * 
 * @author Daniel Sagenschneider
 */
final class HttpDateFormat {

	/**
	 * {@link DateTimeFormatter} for the fixed length HTTP date. This always has a
	 * two digit day and is in GMT (where
	 * {@link DateTimeFormatter#RFC_1123_DATE_TIME} provides a single digit for the
	 * first nine days of the month).
	 */
	static final DateTimeFormatter FORMATTER = DateTimeFormatter
			.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).withZone(ZoneOffset.UTC);

	/**
	 * All access via static methods.
	 */
	private HttpDateFormat() {
	}

}
