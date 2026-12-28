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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import net.officefloor.server.http.HttpHeader;
import net.officefloor.server.http.HttpRequestCookie;
import net.officefloor.server.http.HttpResponseCookie;
import net.officefloor.server.http.HttpResponseCookies;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.server.http.WritableHttpCookie;
import net.officefloor.server.http.WritableHttpHeader;
import net.officefloor.server.http.mock.MockManagedObjectContext;
import net.officefloor.server.http.mock.MockStreamBufferPool;
import net.officefloor.server.stream.StreamBuffer;

/**
 * Tests the {@link HttpResponseCookies}.
 * 
 * @author Daniel Sagenschneider
 */
public class ProcessAwareHttpResponseCookiesTest {

	/**
	 * {@link ProcessAwareHttpResponseCookies} to be tested.
	 */
	private final ProcessAwareHttpResponseCookies cookies = new ProcessAwareHttpResponseCookies(
			new MockManagedObjectContext());

	/**
	 * Expire time.
	 */
	private static final String EXPIRE = "Wed, 09 Jun 2021 10:18:14 GMT";

	/**
	 * Expire {@link TemporalAccessor}.
	 */
	private static final TemporalAccessor TEMPORAL_EXPIRE = DateTimeFormatter.RFC_1123_DATE_TIME.parse(EXPIRE);

	@BeforeEach
	public void setUp() throws Exception {

		// Add the cookies
		this.cookies.setCookie("name", "1");
		this.setCookie("value", "0", (cookie) -> cookie.setValue("2"));
		this.setCookie("expires", "3", (cookie) -> cookie.setExpires(TEMPORAL_EXPIRE));
		this.setCookie("max-age", "4", (cookie) -> cookie.setMaxAge(1000));
		this.setCookie("domain", "5", (cookie) -> cookie.setDomain("officefloor.net"));
		this.setCookie("path", "6", (cookie) -> cookie.setPath("/path"));
		this.setCookie("secure", "7", (cookie) -> cookie.setSecure(true));
		this.setCookie("http", "8", (cookie) -> cookie.setHttpOnly(true));
		this.setCookie("extension", "9", (cookie) -> cookie.addExtension("extend"));
		this.cookies.setCookie(new HttpRequestCookie() {
			@Override
			public String getName() {
				return "extensions";
			}

			@Override
			public String getValue() {
				return "10";
			}
		}, (init) -> init.addExtension("one").addExtension("two=2").addExtension("three"));
		this.setCookie("all", "0",
				(cookie) -> cookie.setValue("11").setExpires(TEMPORAL_EXPIRE).setMaxAge(10)
						.setDomain("mock.officefloor.net").setPath("/all").setSecure(true).setHttpOnly(true)
						.addExtension("extension"));
	}

	/**
	 * Sets a {@link HttpResponseCookie}.
	 * 
	 * @param name                Name.
	 * @param value               Value.
	 * @param attributeConfigurer Attribute configurer.
	 */
	private void setCookie(String name, String value,
			Function<HttpResponseCookie, HttpResponseCookie> attributeConfigurer) {
		HttpResponseCookie original = this.cookies.setCookie(name, value);
		HttpResponseCookie updated = attributeConfigurer.apply(original);
		assertSame(original, updated, "Incorrect returned cookie");
	}

	/**
	 * Ensure <code>Expires</code> is the fixed length HTTP date in GMT (two digit
	 * day), whatever the time zone of the value.
	 */
	@Test
	public void expiresAsHttpDate() {
		final String expected = "name=value; Expires=Sun, 03 Jan 2027 04:05:06 GMT";
		ProcessAwareHttpResponseCookies cookies = new ProcessAwareHttpResponseCookies(new MockManagedObjectContext());
		WritableHttpCookie cookie = (WritableHttpCookie) cookies.setCookie("name", "value");
		cookie.setExpires(java.time.Instant.parse("2027-01-03T04:05:06Z"));
		assertEquals(expected, cookie.toResponseHeaderValue(), "Incorrect expires for instant");
		cookie.setExpires(java.time.ZonedDateTime.parse("2027-01-03T15:05:06+11:00"));
		assertEquals(expected, cookie.toResponseHeaderValue(), "Incorrect expires for zoned time");
	}

	/**
	 * Ensure <code>Expires</code> without a time zone is refused when specified
	 * (rather than failing writing the response).
	 */
	@Test
	public void expiresMustBeInstant() {
		ProcessAwareHttpResponseCookies cookies = new ProcessAwareHttpResponseCookies(new MockManagedObjectContext());
		HttpResponseCookie cookie = cookies.setCookie("name", "value");
		try {
			cookie.setExpires(java.time.LocalDateTime.of(2027, 1, 3, 4, 5, 6));
			org.junit.jupiter.api.Assertions.fail("Should not be successful");
		} catch (IllegalArgumentException ex) {
			assertEquals("Expires must be an instant in time (such as Instant or ZonedDateTime), but was "
					+ java.time.LocalDateTime.class.getName(), ex.getMessage(), "Incorrect cause");
		}
		assertEquals("name=value", ((WritableHttpCookie) cookie).toResponseHeaderValue(), "Should not set expires");
	}

	/**
	 * Ensure removing a {@link HttpResponseCookie} that is no longer contained
	 * indicates not removed (including when there are no cookies).
	 */
	@Test
	public void removeCookieNotContained() {
		ProcessAwareHttpResponseCookies empty = new ProcessAwareHttpResponseCookies(new MockManagedObjectContext());
		HttpResponseCookie cookie = empty.setCookie("name", "value");
		assertTrue(empty.removeCookie(cookie), "Should remove cookie");
		assertFalse(empty.removeCookie(cookie), "Cookie already removed (now empty)");
		assertFalse(empty.iterator().hasNext(), "Should be no cookies");
	}

	/**
	 * Ensure Cookie names are case sensitive, in both setting and getting the
	 * Cookie.
	 */
	@Test
	public void cookieNameCaseSensitive() {
		ProcessAwareHttpResponseCookies cookies = new ProcessAwareHttpResponseCookies(new MockManagedObjectContext());
		cookies.setCookie("NAME", "upper");
		cookies.setCookie("name", "lower");
		assertEquals("upper", cookies.getCookie("NAME").getValue(), "Incorrect upper case cookie");
		assertEquals("lower", cookies.getCookie("name").getValue(), "Incorrect lower case cookie");
		assertEquals(null, cookies.getCookie("Name"), "Should not match on different case");
	}

	/**
	 * Ensure can add {@link HttpRequestCookie} instances and iterate over them.
	 */
	@Test
	public void getHeaders() {

		// Ensure can iterate over all cookies
		assertCookieNames(this.cookies, "name", "value", "expires", "max-age", "domain", "path", "secure", "http",
				"extension", "extensions", "all");

		// Ensure can get by name
		assertCookie(this.cookies.getCookie("name"), "name", "1");
		assertCookie(this.cookies.getCookie("value"), "value", "2");
		assertCookie(this.cookies.getCookie("expires"), "expires", "3", expires(EXPIRE));
		assertCookie(this.cookies.getCookie("max-age"), "max-age", "4", maxAge(1000));
		assertCookie(this.cookies.getCookie("domain"), "domain", "5", domain("officefloor.net"));
		assertCookie(this.cookies.getCookie("path"), "path", "6", path("/path"));
		assertCookie(this.cookies.getCookie("secure"), "secure", "7", secure(true));
		assertCookie(this.cookies.getCookie("http"), "http", "8", httpOnly(true));
		assertCookie(this.cookies.getCookie("extension"), "extension", "9", extension("extend"));
		assertCookie(this.cookies.getCookie("extensions"), "extensions", "10", extension("one"), extension("two=2"),
				extension("three"));
		assertCookie(this.cookies.getCookie("all"), "all", "11", expires(EXPIRE), maxAge(10),
				domain("mock.officefloor.net"), path("/all"), secure(true), httpOnly(true), extension("extension"));
	}

	/**
	 * Ensure can set details on the same {@link HttpResponseCookie}.
	 */
	@Test
	public void overwriteCookie() {
		HttpResponseCookie expires = this.cookies.getCookie("expires");
		HttpResponseCookie overwrite = this.cookies.setCookie("expires", "overwrite");
		assertSame(expires, overwrite, "Should be same cookie");
		assertCookie(overwrite, "expires", "overwrite", expires(EXPIRE));
	}

	/**
	 * Ensure can clear attributes.
	 */
	@Test
	public void clearAttributes() {
		HttpResponseCookie all = this.cookies.getCookie("all");
		assertEquals("/all", all.getPath(), "Ensure obtained all");
		all.clearAttributes();
		assertCookie(all, "all", "11");
	}

	/**
	 * Ensure can remove {@link HttpResponseCookie}.
	 */
	@Test
	public void removeCookie() {
		HttpResponseCookie cookie = this.cookies.getCookie("value");

		// Remove the cookie
		assertTrue(this.cookies.removeCookie(cookie), "Cookie should be removed");
		assertCookieNames(this.cookies, "name", "expires", "max-age", "domain", "path", "secure", "http", "extension",
				"extensions", "all");

		// Removing the same cookie should have not effect
		assertFalse(this.cookies.removeCookie(cookie), "Cookie already removed");
		assertCookieNames(this.cookies, "name", "expires", "max-age", "domain", "path", "secure", "http", "extension",
				"extensions", "all");
	}

	/**
	 * Ensure can remove {@link HttpResponseCookie} instances by {@link Iterator}.
	 */
	@Test
	public void removeCookiesByIterator() {

		// Remove via all cookies iterator
		Iterator<HttpResponseCookie> iterator = this.cookies.iterator();
		iterator.next(); // move to first
		iterator.remove();
		assertCookieNames(this.cookies, "value", "expires", "max-age", "domain", "path", "secure", "http", "extension",
				"extensions", "all");
		HttpResponseCookie cookie = iterator.next();
		assertEquals("value", cookie.getName(), "Incorrect next cookie after removing");
	}

	/**
	 * Ensure correct writing of {@link WritableHttpHeader}.
	 */
	@Test
	public void writtenHeaderBytes() throws IOException {

		// Obtain writer
		MockStreamBufferPool bufferPool = new MockStreamBufferPool();
		StreamBuffer<ByteBuffer> buffer = bufferPool.getPooledStreamBuffer();

		// Write the headers
		WritableHttpCookie header = this.cookies.getWritableHttpCookie();
		while (header != null) {
			header.write(buffer, bufferPool);
			header = header.next;
		}

		// Obtain the content
		MockStreamBufferPool.releaseStreamBuffers(buffer);
		String content = MockStreamBufferPool.getContent(buffer, ServerHttpConnection.HTTP_CHARSET);

		// Ensure correct content
		StringBuilder expected = new StringBuilder();
		expected.append("set-cookie: name=1\r\n");
		expected.append("set-cookie: value=2\r\n");
		expected.append("set-cookie: expires=3; Expires=" + EXPIRE + "\r\n");
		expected.append("set-cookie: max-age=4; Max-Age=1000\r\n");
		expected.append("set-cookie: domain=5; Domain=officefloor.net\r\n");
		expected.append("set-cookie: path=6; Path=/path\r\n");
		expected.append("set-cookie: secure=7; Secure\r\n");
		expected.append("set-cookie: http=8; HttpOnly\r\n");
		expected.append("set-cookie: extension=9; extend\r\n");
		expected.append("set-cookie: extensions=10; one; two=2; three\r\n");
		expected.append("set-cookie: all=11; Expires=" + EXPIRE
				+ "; Max-Age=10; Domain=mock.officefloor.net; Path=/all; Secure; HttpOnly; extension\r\n");
		assertEquals(expected.toString(), content, "Incorrect HTTP headers content");
	}

	private static Attribute expires(String expires) {
		return new Attribute(AttributeType.EXPIRES, DateTimeFormatter.RFC_1123_DATE_TIME.parse(expires));
	}

	private static Attribute maxAge(long maxAge) {
		return new Attribute(AttributeType.MAX_AGE, maxAge);
	}

	private static Attribute domain(String domain) {
		return new Attribute(AttributeType.DOMAIN, domain);
	}

	private static Attribute path(String path) {
		return new Attribute(AttributeType.PATH, path);
	}

	private static Attribute secure(boolean isSecure) {
		return new Attribute(AttributeType.SECURE, isSecure);
	}

	private static Attribute httpOnly(boolean isHttpOnly) {
		return new Attribute(AttributeType.HTTP_ONLY, isHttpOnly);
	}

	private static Attribute extension(String extension) {
		return new Attribute(AttributeType.EXTENSION, extension);
	}

	/**
	 * Asserts the {@link HttpResponseCookie}.
	 * 
	 * @param cookie     {@link HttpResponseCookie}.
	 * @param name       Name.
	 * @param value      Value.
	 * @param attributes Expected {@link Attribute} values. Not included
	 *                   {@link Attribute} instances are considered to have default
	 *                   values.
	 */
	private static void assertCookie(HttpResponseCookie cookie, String name, String value, Attribute... attributes) {

		// Capture the expected response header value
		StringBuilder header = new StringBuilder();
		header.append(name + "=" + value);

		// Load the attributes
		TemporalAccessor expires = null;
		long maxAge = HttpResponseCookie.BROWSER_SESSION_MAX_AGE;
		String domain = null;
		String path = null;
		boolean isSecure = false;
		boolean isHttpOnly = false;
		List<String> extensions = new ArrayList<>();
		for (Attribute attribute : attributes) {
			switch (attribute.type) {
			case EXPIRES:
				expires = (TemporalAccessor) attribute.value;
				header.append(
						"; Expires=" + DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", java.util.Locale.US)
								.withZone(ZoneId.of("GMT")).format(expires));
				break;
			case MAX_AGE:
				maxAge = (Long) attribute.value;
				header.append("; Max-Age=" + maxAge);
				break;
			case DOMAIN:
				domain = (String) attribute.value;
				header.append("; Domain=" + domain);
				break;
			case PATH:
				path = (String) attribute.value;
				header.append("; Path=" + path);
				break;
			case SECURE:
				isSecure = (Boolean) attribute.value;
				if (isSecure) {
					header.append("; Secure");
				}
				break;
			case HTTP_ONLY:
				isHttpOnly = (Boolean) attribute.value;
				if (isHttpOnly) {
					header.append("; HttpOnly");
				}
				break;
			case EXTENSION:
				extensions.add((String) attribute.value);
				header.append("; " + attribute.value);
				break;
			}
		}

		// Assert the attributes
		assertCookie(cookie, name, value, expires, maxAge, domain, path, isSecure, isHttpOnly,
				extensions.toArray(new String[0]));

		// Ensure appropriate to response value
		assertEquals(WritableHttpCookie.class, cookie.getClass(), "Cookie should be writable");
		assertEquals(header.toString(), ((WritableHttpCookie) cookie).toResponseHeaderValue(),
				"Incorrect response value");
	}

	private static enum AttributeType {
		EXPIRES, MAX_AGE, DOMAIN, PATH, SECURE, HTTP_ONLY, EXTENSION
	}

	private static class Attribute {

		private final AttributeType type;

		private final Object value;

		private Attribute(AttributeType type, Object value) {
			this.type = type;
			this.value = value;
		}
	}

	/**
	 * Asserts the {@link HttpResponseCookie}.
	 * 
	 * @param cookie     {@link HttpResponseCookie}.
	 * @param name       Name.
	 * @param value      Value.
	 * @param expires    Expires.
	 * @param maxAge     Max-age.
	 * @param domain     Domain.
	 * @param path       Path.
	 * @param isSecure   Indicates if secure.
	 * @param isHttpOnly Indicates if HTTP only.
	 * @param extensions Expected extensions.
	 */
	private static void assertCookie(HttpResponseCookie cookie, String name, String value, TemporalAccessor expires,
			long maxAge, String domain, String path, boolean isSecure, boolean isHttpOnly, String... extensions) {
		assertEquals(name, cookie.getName(), "Incorrect name");
		assertEquals(value, cookie.getValue(), "Incorrect value");
		if (expires == null) {
			assertEquals(expires, cookie.getExpires(), "Incorrect expires");
		} else {
			assertEquals(expires.toString(), cookie.getExpires().toString(), "Incorect expires");
		}
		assertEquals(maxAge, cookie.getMaxAge(), "Incorrect max-age");
		assertEquals(domain, cookie.getDomain(), "Incorrect domain");
		assertEquals(path, cookie.getPath(), "Incorrect path");
		assertEquals(isSecure, cookie.isSecure(), "Incorrect secure");
		assertEquals(isHttpOnly, cookie.isHttpOnly(), "Incorrect HTTP only");
		String[] actualExtensions = cookie.getExtensions();
		assertEquals(extensions.length, actualExtensions.length, "Incorrect number of extensions");
		for (int i = 0; i < extensions.length; i++) {
			assertEquals(extensions[i], actualExtensions[i], "Incorrect extension " + i);
		}
	}

	/**
	 * Asserts the {@link HttpHeader} instances.
	 * 
	 * @param cookies             {@link Iterator} over the
	 *                            {@link HttpResponseCookie} instances.
	 * @param expectedHeaderNames Expected {@link HttpResponseCookie} names in order
	 *                            as per {@link Iterator}.
	 */
	private static void assertCookieNames(Iterable<? extends HttpResponseCookie> cookies,
			String... expectedCookieNames) {
		assertCookieNames(cookies.iterator(), expectedCookieNames);
	}

	/**
	 * Asserts the Cookie instances.
	 * 
	 * @param cookies             {@link Iterator} over the
	 *                            {@link HttpResponseCookie} instances.
	 * @param expectedCookieNames Expected {@link HttpResponseCookie} names in order
	 *                            as per {@link Iterator}.
	 */
	private static void assertCookieNames(Iterator<? extends HttpResponseCookie> cookies,
			String... expectedCookieNames) {
		for (int i = 0; i < expectedCookieNames.length; i++) {
			assertTrue(cookies.hasNext(), "Should have HTTP Cookie " + i);
			HttpResponseCookie cookie = cookies.next();
			assertEquals(expectedCookieNames[i], cookie.getName(), "Incorrect HTTP Cookie " + i);
		}
		assertFalse(cookies.hasNext(), "Should be no further Cookies");
	}

}
