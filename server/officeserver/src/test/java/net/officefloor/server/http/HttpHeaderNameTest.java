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

import java.util.Locale;

import org.junit.jupiter.api.Test;

/**
 * Tests the {@link HttpHeaderName}.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpHeaderNameTest {

	/**
	 * Ensure the name is lower cased the same whatever the default
	 * {@link Locale} (in Turkish <code>I</code> lower cases to a dotless
	 * <code>i</code>, that is not a character of a header name).
	 */
	@Test
	public void lowerCaseNotByDefaultLocale() {
		Locale defaultLocale = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr-TR"));
			HttpHeaderName name = new HttpHeaderName("Content-ID");
			assertEquals("content-id", name.getName(), "Incorrect name");
		} finally {
			Locale.setDefault(defaultLocale);
		}
	}

	/**
	 * Ensure able to maintain case.
	 */
	@Test
	public void maintainCase() {
		assertEquals("Content-ID", new HttpHeaderName("Content-ID", true).getName(), "Incorrect name");
	}

}
