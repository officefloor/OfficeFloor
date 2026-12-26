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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;

import net.officefloor.server.http.mock.MockStreamBufferPool;
import net.officefloor.server.stream.StreamBuffer;

/**
 * Tests the {@link HttpException} writing its HTTP response.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpExceptionTest {

	/**
	 * Ensure indicates no entity (so the client is not left waiting on the
	 * connection for the entity).
	 */
	@Test
	public void noEntity() {
		String response = this.write(new HttpException(HttpStatus.BAD_REQUEST), false);
		assertEquals("http/1.1 400 bad request\r\ncontent-length: 0\r\n\r\n", response.toLowerCase(),
				"Incorrect response");
	}

	/**
	 * Ensure the headers and entity are sent.
	 */
	@Test
	public void entity() {
		String response = this.write(new HttpException(HttpStatus.BAD_REQUEST,
				new WritableHttpHeader[] { new WritableHttpHeader("name", "value") }, "caf\u00e9"), false);
		String[] headAndEntity = response.split("\r\n\r\n", 2);
		assertEquals(2, headAndEntity.length, "Should have end of headers: " + response);
		String head = headAndEntity[0].toLowerCase();
		assertTrue(head.startsWith("http/1.1 400 bad request\r\n"), "Incorrect status line: " + head);
		assertTrue(head.contains("\r\nname: value"), "Should have header: " + head);
		assertTrue(head.contains("\r\ncontent-type: text/plain"), "Should have content-type: " + head);
		assertTrue(head.contains("\r\ncontent-length: 5"), "Should have content-length (in bytes): " + head);
		assertEquals("caf\u00e9", headAndEntity[1], "Incorrect entity");
	}

	/**
	 * Ensure the stack trace is sent as text.
	 */
	@Test
	public void stackTrace() {
		String response = this.write(new HttpException(HttpStatus.INTERNAL_SERVER_ERROR, new Exception("TEST")),
				true);
		String[] headAndEntity = response.split("\r\n\r\n", 2);
		String head = headAndEntity[0].toLowerCase();
		assertTrue(head.contains("\r\ncontent-type: text/plain"), "Should have content-type: " + head);
		assertTrue(
				head.contains("\r\ncontent-length: "
						+ headAndEntity[1].getBytes(ServerHttpConnection.DEFAULT_HTTP_ENTITY_CHARSET).length),
				"Should have content-length: " + head);
		assertTrue(headAndEntity[1].contains("java.lang.Exception: TEST"), "Should have stack trace");
	}

	/**
	 * Writes the response.
	 */
	private String write(HttpException exception, boolean isIncludeStackTrace) {
		MockStreamBufferPool pool = new MockStreamBufferPool();
		StreamBuffer<ByteBuffer> head = pool.getPooledStreamBuffer();
		exception.writeHttpResponse(HttpVersion.HTTP_1_1, isIncludeStackTrace, head, pool);
		MockStreamBufferPool.releaseStreamBuffers(head);
		return MockStreamBufferPool.getContent(head, ServerHttpConnection.DEFAULT_HTTP_ENTITY_CHARSET);
	}

}
