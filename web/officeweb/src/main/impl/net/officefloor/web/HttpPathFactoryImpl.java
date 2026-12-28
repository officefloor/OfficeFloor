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

import java.io.IOException;

import net.officefloor.server.http.HttpException;
import net.officefloor.web.build.HttpPathFactory;
import net.officefloor.web.value.retrieve.ValueRetriever;

/**
 * Factory to create the HTTP path.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpPathFactoryImpl<T> implements HttpPathFactory<T> {

	/**
	 * Segment of the path.
	 */
	public static abstract class Segment<T> {

		/**
		 * Writes the values.
		 * 
		 * @param values
		 *            Values.
		 * @param target
		 *            {@link Appendable}.
		 * @throws Exception
		 *             Failure in writing value.
		 */
		protected abstract void write(T values, Appendable target) throws Exception;
	}

	/**
	 * Static {@link Segment}.
	 */
	public static class StaticSegment<T> extends Segment<T> {

		/**
		 * Static path.
		 */
		private final String staticPath;

		/**
		 * Instantiate.
		 * 
		 * @param staticPath
		 *            Static path.
		 */
		public StaticSegment(String staticPath) {
			this.staticPath = staticPath;
		}

		/*
		 * =================== Segment ===================
		 */

		@Override
		protected void write(Object values, Appendable target) throws Exception {
			target.append(this.staticPath);
		}
	}

	/**
	 * Parameter {@link Segment}.
	 */
	public static class ParameterSegment<T> extends Segment<T> {

		/**
		 * Property name to obtain value.
		 */
		private final String propertyName;

		/**
		 * {@link ValueRetriever} to obtain the value.
		 */
		private final ValueRetriever<T> valueRetriever;

		/**
		 * Indicates if the parameter is the rest of the path, so its value may
		 * contain multiple path segments (the <code>/</code> is kept).
		 */
		private final boolean isRestOfPath;

		/**
		 * Instantiate.
		 * 
		 * @param propertyName
		 *            Property name to obtain value.
		 * @param valueRetriever
		 *            {@link ValueRetriever} to obtain the value.
		 * @param isRestOfPath
		 *            Indicates if the parameter is the rest of the path.
		 */
		public ParameterSegment(String propertyName, ValueRetriever<T> valueRetriever, boolean isRestOfPath) {
			this.propertyName = propertyName;
			this.valueRetriever = valueRetriever;
			this.isRestOfPath = isRestOfPath;
		}

		/*
		 * =================== Segment ===================
		 */

		@Override
		protected void write(T values, Appendable target) throws Exception {

			// Obtain the parameter value
			Object value = this.valueRetriever.retrieveValue(values, this.propertyName);
			if (value == null) {
				value = "";
			}

			// Write the value (encoded, so it remains the value of the parameter)
			encodePathValue(value.toString(), this.isRestOfPath, target);
		}
	}

	/**
	 * Hexadecimal characters.
	 */
	private static final char[] HEX = "0123456789ABCDEF".toCharArray();

	/**
	 * Writes the path parameter value, percent encoding (as UTF-8) all but the
	 * unreserved characters of a URL. This keeps the value within its part of
	 * the path. It is the reverse of decoding the path parameter of a request.
	 * 
	 * @param value       Value.
	 * @param isKeepSlash <code>true</code> to not encode <code>/</code>.
	 * @param target      Target to receive the encoded value.
	 * @throws IOException If fails to write to target.
	 */
	static void encodePathValue(String value, boolean isKeepSlash, Appendable target) throws IOException {
		for (int i = 0; i < value.length(); i++) {
			char character = value.charAt(i);

			// Unreserved characters do not require encoding
			if (((character >= 'a') && (character <= 'z')) || ((character >= 'A') && (character <= 'Z'))
					|| ((character >= '0') && (character <= '9')) || (character == '-') || (character == '.')
					|| (character == '_') || (character == '~') || (isKeepSlash && (character == '/'))) {
				target.append(character);
				continue;
			}

			// Obtain the code point (unpaired surrogate becomes replacement character)
			int codePoint = character;
			if (Character.isHighSurrogate(character) && ((i + 1) < value.length())
					&& Character.isLowSurrogate(value.charAt(i + 1))) {
				codePoint = Character.toCodePoint(character, value.charAt(++i));
			} else if (Character.isSurrogate(character)) {
				codePoint = 0xFFFD;
			}

			// Encode the UTF-8 bytes of the code point
			if (codePoint < 0x80) {
				encodeByte(codePoint, target);
			} else if (codePoint < 0x800) {
				encodeByte(0xC0 | (codePoint >> 6), target);
				encodeByte(0x80 | (codePoint & 0x3F), target);
			} else if (codePoint < 0x10000) {
				encodeByte(0xE0 | (codePoint >> 12), target);
				encodeByte(0x80 | ((codePoint >> 6) & 0x3F), target);
				encodeByte(0x80 | (codePoint & 0x3F), target);
			} else {
				encodeByte(0xF0 | (codePoint >> 18), target);
				encodeByte(0x80 | ((codePoint >> 12) & 0x3F), target);
				encodeByte(0x80 | ((codePoint >> 6) & 0x3F), target);
				encodeByte(0x80 | (codePoint & 0x3F), target);
			}
		}
	}

	/**
	 * Writes the percent encoded byte.
	 * 
	 * @param value  Byte value.
	 * @param target Target to receive the encoded byte.
	 * @throws IOException If fails to write to target.
	 */
	private static void encodeByte(int value, Appendable target) throws IOException {
		target.append('%').append(HEX[(value >> 4) & 0xF]).append(HEX[value & 0xF]);
	}

	/**
	 * {@link ThreadLocal} {@link StringBuilder}.
	 */
	private static ThreadLocal<StringBuilder> stringBuilder = new ThreadLocal<StringBuilder>() {
		@Override
		protected StringBuilder initialValue() {
			return new StringBuilder();
		}
	};

	/**
	 * Type to obtain values.
	 */
	private final Class<T> valuesType;

	/**
	 * {@link Segment} instances to create the path.
	 */
	private final Segment<T>[] segments;

	/**
	 * Instantiate.
	 * 
	 * @param valuesType
	 *            Type to obtain values.
	 * @param segments
	 *            {@link Segment} instances.
	 */
	public HttpPathFactoryImpl(Class<T> valuesType, Segment<T>[] segments) {
		this.valuesType = valuesType;
		this.segments = segments;
	}

	/*
	 * ==================== HttpPathFactory ====================
	 */

	@Override
	public Class<T> getValuesType() {
		return this.valuesType;
	}

	@Override
	public String createApplicationClientPath(T values) throws HttpException {
		try {

			// Obtain the string builder to create the path
			StringBuilder buffer = stringBuilder.get();
			buffer.setLength(0);

			// Generate the path
			for (int i = 0; i < this.segments.length; i++) {
				Segment<T> segment = this.segments[i];
				segment.write(values, buffer);
			}

			// Return the path
			return buffer.toString();

		} catch (Exception ex) {
			throw new HttpException(ex);
		}
	}

}
