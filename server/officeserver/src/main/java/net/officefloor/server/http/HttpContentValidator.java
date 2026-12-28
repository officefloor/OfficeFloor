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


package net.officefloor.server.http;

/**
 * <p>
 * Validates the text the application provides for the head of the HTTP response
 * (status message, header names and values, cookies).
 * <p>
 * Text that would change the structure of the HTTP response is rejected. In
 * particular, a line break would start another header (or the entity).
 * <p>
 * Invalid text is rejected, rather than having the invalid characters removed
 * or replaced. Removing or replacing would send something other than what the
 * application provided.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpContentValidator {

	/**
	 * Indicates the characters valid within a token (such as a header name or
	 * cookie name). Indexed by the character.
	 */
	private static final boolean[] IS_TOKEN_CHARACTER = new boolean[128];

	static {
		for (char character = '0'; character <= '9'; character++) {
			IS_TOKEN_CHARACTER[character] = true;
		}
		for (char character = 'a'; character <= 'z'; character++) {
			IS_TOKEN_CHARACTER[character] = true;
		}
		for (char character = 'A'; character <= 'Z'; character++) {
			IS_TOKEN_CHARACTER[character] = true;
		}
		for (char character : "!#$%&'*+-.^_`|~".toCharArray()) {
			IS_TOKEN_CHARACTER[character] = true;
		}
	}

	/**
	 * Validates the token (such as a header name or cookie name). Must be one or
	 * more letters, digits or the characters <code>!#$%&amp;'*+-.^_`|~</code>
	 * 
	 * @param token       Token.
	 * @param description Description of what the token is, for the message of the
	 *                    {@link IllegalArgumentException}.
	 * @return Token.
	 * @throws IllegalArgumentException If the token is not valid.
	 */
	public static String validateToken(String token, String description) throws IllegalArgumentException {
		int length = token.length();
		if (length == 0) {
			throw new IllegalArgumentException("Invalid " + description + " (must not be empty)");
		}
		for (int i = 0; i < length; i++) {
			char character = token.charAt(i);
			if ((character >= IS_TOKEN_CHARACTER.length) || (!IS_TOKEN_CHARACTER[character])) {
				throw invalidCharacter(description, character, i);
			}
		}
		return token;
	}

	/**
	 * Validates the value (such as a header value or status message). May only
	 * contain the visible US-ASCII characters, space and tab.
	 * 
	 * @param value       Value.
	 * @param description Description of what the value is, for the message of the
	 *                    {@link IllegalArgumentException}.
	 * @return Value.
	 * @throws IllegalArgumentException If the value is not valid.
	 */
	public static String validateValue(String value, String description) throws IllegalArgumentException {
		for (int i = 0, length = value.length(); i < length; i++) {
			char character = value.charAt(i);
			if (((character < 0x20) && (character != '\t')) || (character >= 0x7f)) {
				throw invalidCharacter(description, character, i);
			}
		}
		return value;
	}

	/**
	 * Validates the value of a cookie, or of an attribute of the cookie. May only
	 * contain the visible US-ASCII characters and space, except for
	 * <code>;</code> that separates the attributes of the cookie.
	 * 
	 * @param value       Value. May be <code>null</code>.
	 * @param description Description of what the value is, for the message of the
	 *                    {@link IllegalArgumentException}.
	 * @return Value.
	 * @throws IllegalArgumentException If the value is not valid.
	 */
	public static String validateCookieValue(String value, String description) throws IllegalArgumentException {
		if (value == null) {
			return null;
		}
		for (int i = 0, length = value.length(); i < length; i++) {
			char character = value.charAt(i);
			if ((character < 0x20) || (character >= 0x7f) || (character == ';')) {
				throw invalidCharacter(description, character, i);
			}
		}
		return value;
	}

	/**
	 * Creates the {@link IllegalArgumentException} for the invalid character. The
	 * text itself is not included, as it is typically logged.
	 * 
	 * @param description Description of the text.
	 * @param character   Invalid character.
	 * @param index       Index of the invalid character.
	 * @return {@link IllegalArgumentException}.
	 */
	private static IllegalArgumentException invalidCharacter(String description, char character, int index) {
		return new IllegalArgumentException("Invalid " + description + " (character 0x"
				+ Integer.toHexString(character).toUpperCase() + " at index " + index + ")");
	}

	/**
	 * All access via static methods.
	 */
	private HttpContentValidator() {
	}

}
