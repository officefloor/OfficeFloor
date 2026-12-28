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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/**
 * Tests the {@link HttpDateFormat}.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpDateFormatTest {

	/**
	 * Ensure the day is two digits.
	 */
	@Test
	public void twoDigitDay() {
		assertEquals("Sun, 03 Jan 2027 04:05:06 GMT",
				HttpDateFormat.FORMATTER.format(Instant.parse("2027-01-03T04:05:06Z")));
		assertEquals("Thu, 31 Dec 2026 23:59:59 GMT",
				HttpDateFormat.FORMATTER.format(Instant.parse("2026-12-31T23:59:59Z")));
	}

}
