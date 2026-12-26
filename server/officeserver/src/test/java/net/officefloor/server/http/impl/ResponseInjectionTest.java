/*-
 * #%L
 * HTTP Server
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

package net.officefloor.server.http.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import net.officefloor.server.http.HttpHeaderName;
import net.officefloor.server.http.HttpHeaderValue;
import net.officefloor.server.http.HttpResponseCookie;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.WritableHttpCookie;
import net.officefloor.server.http.mock.MockManagedObjectContext;

/**
 * <p>
 * Ensures the application can not write content into the HTTP response that
 * changes the structure of the response.
 * <p>
 * Typically, this is from the application including data from the request in a
 * header or cookie. A line break in that data must not start another header
 * (or the entity) of the response.
 * 
 * @author Daniel Sagenschneider
 */
public class ResponseInjectionTest {

	/**
	 * Text that would add another header to the response.
	 */
	private static final String INJECT = "value\r\nSet-Cookie: injected=1";

	/**
	 * Text that would add another header to the response, should each character be
	 * written as only its low byte (\u010D is written as carriage return and
	 * \u010A as line feed).
	 */
	private static final String INJECT_LOW_BYTE = "value\u010D\u010ASet-Cookie: injected=1";

	/**
	 * {@link ProcessAwareHttpResponseHeaders}.
	 */
	private final ProcessAwareHttpResponseHeaders headers = new ProcessAwareHttpResponseHeaders(
			new MockManagedObjectContext());

	/**
	 * {@link ProcessAwareHttpResponseCookies}.
	 */
	private final ProcessAwareHttpResponseCookies cookies = new ProcessAwareHttpResponseCookies(
			new MockManagedObjectContext());

	/**
	 * Ensure valid header is accepted.
	 */
	@Test
	public void validHeader() {
		final String ALL_VALID_CHARACTERS = "!#$%&'*+-.^_`|~0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
		this.headers.addHeader(ALL_VALID_CHARACTERS, "value");
		assertEquals("value", this.headers.getHeader(ALL_VALID_CHARACTERS).getValue());

		// All visible characters, space and tab are valid in the value
		StringBuilder value = new StringBuilder("\t");
		for (char character = 0x20; character < 0x7f; character++) {
			value.append(character);
		}
		this.headers.addHeader("name", value.toString());
		assertEquals(value.toString(), this.headers.getHeader("name").getValue());
	}

	/**
	 * Ensure not able to inject via the header value.
	 */
	@Test
	public void headerValue() {
		for (String value : new String[] { INJECT, INJECT_LOW_BYTE, "line\nfeed", "carriage\rreturn", "null\0",
				"delete\u007f", "escape\u001b", "non-ascii-\u00e9" }) {
			assertInvalid(() -> new HttpHeaderValue(value));
			assertInvalid(() -> this.headers.addHeader("name", value));
			assertInvalid(() -> this.headers.addHeader(new HttpHeaderName("name"), value));
		}
	}

	/**
	 * Ensure not able to inject via the header name.
	 */
	@Test
	public void headerName() {
		for (String name : new String[] { "", "name\r\nSet-Cookie: injected=1\r\nx", "name: value\r\nx", "na me",
				"name:", "name\t", "n\u00e4me", "n\u010Dme", "name\0", "(name)", "na,me", "na;me", "na=me",
				"\"name\"" }) {
			assertInvalid(() -> new HttpHeaderName(name));
			assertInvalid(() -> new HttpHeaderName(name, true));
			assertInvalid(() -> this.headers.addHeader(name, "value"));
			assertInvalid(() -> this.headers.addHeader(name, new HttpHeaderValue("value")));
		}
	}

	/**
	 * Ensure not able to inject via the status message.
	 */
	@Test
	public void statusMessage() {
		assertEquals("Custom message", new HttpStatus(299, "Custom message").getStatusMessage());
		for (String message : new String[] { "OK\r\nSet-Cookie: injected=1", INJECT_LOW_BYTE, "line\nfeed", "null\0",
				"non-ascii-\u00e9" }) {
			assertInvalid(() -> new HttpStatus(200, message));
		}
	}

	/**
	 * Ensure valid cookie is accepted.
	 */
	@Test
	public void validCookie() {
		HttpResponseCookie cookie = this.cookies.setCookie("name", "value");
		cookie.setValue("another value, with \"quotes\"").setDomain("officefloor.net").setPath("/path")
				.addExtension("SameSite=Strict");
		assertEquals("another value, with \"quotes\"", cookie.getValue());
	}

	/**
	 * Ensure not able to inject via the cookie name.
	 */
	@Test
	public void cookieName() {
		for (String name : new String[] { "", "name\r\nSet-Cookie: injected", "name=injected", "na me", "na;me",
				"n\u010Dme", "n\u00e4me" }) {
			assertInvalid(() -> this.cookies.setCookie(name, "value"));
		}
	}

	/**
	 * Ensure not able to inject via the cookie value and attributes. This includes
	 * adding attributes to the cookie by the <code>;</code> separator.
	 */
	@Test
	public void cookieValueAndAttributes() {
		for (String value : new String[] { INJECT, INJECT_LOW_BYTE, "line\nfeed", "null\0", "non-ascii-\u00e9",
				"value; Domain=other.com" }) {
			assertInvalid(() -> this.cookies.setCookie("name", value));
			HttpResponseCookie cookie = this.cookies.setCookie("cookie", "value");
			assertInvalid(() -> cookie.setValue(value));
			assertInvalid(() -> cookie.setDomain(value));
			assertInvalid(() -> cookie.setPath(value));
			assertInvalid(() -> cookie.addExtension(value));

			// Cookie is unchanged
			assertEquals("cookie=value", ((WritableHttpCookie) cookie).toResponseHeaderValue());
		}
	}

	/**
	 * Asserts the content is not valid.
	 * 
	 * @param executable {@link Executable} providing the invalid content.
	 */
	private static void assertInvalid(Executable executable) {
		assertThrows(IllegalArgumentException.class, executable);
	}

}
