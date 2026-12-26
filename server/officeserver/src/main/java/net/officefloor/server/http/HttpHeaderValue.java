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

import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;

/**
 * <p>
 * Provides formatting of values for {@link HttpHeader} values.
 * <p>
 * Also provides means for common {@link HttpHeader} values in already encoded
 * HTTP bytes for faster writing.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpHeaderValue {

	/**
	 * Value.
	 */
	private final String value;

	/**
	 * Pre-encoded bytes of value ready for HTTP output.
	 */
	private final byte[] encodedValue;

	/**
	 * Instantiate.
	 * 
	 * @param value {@link HttpHeaderValue}.
	 * @throws IllegalArgumentException If the value contains characters not valid
	 *                                  for a HTTP header value (such as a line
	 *                                  break).
	 */
	public HttpHeaderValue(String value) throws IllegalArgumentException {
		this.value = HttpContentValidator.validateValue(value, "HTTP header value");
		this.encodedValue = this.value.getBytes(ServerHttpConnection.HTTP_CHARSET);
	}

	/**
	 * Obtains the value.
	 * 
	 * @return value.
	 */
	public String getValue() {
		return this.value;
	}

	/**
	 * Writes this {@link HttpHeaderValue} to the {@link StreamBuffer}.
	 * 
	 * @param <B>        Buffer type.
	 * @param head       Head {@link StreamBuffer} of linked list of
	 *                   {@link StreamBuffer} instances.
	 * @param bufferPool {@link StreamBufferPool}.
	 */
	public <B> void write(StreamBuffer<B> head, StreamBufferPool<B> bufferPool) {
		StreamBuffer.write(this.encodedValue, head, bufferPool);
	}

}
