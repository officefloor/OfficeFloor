/*-
 * #%L
 * Default OfficeFloor HTTP Server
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

package net.officefloor.server.http.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;

import org.junit.jupiter.api.Test;

import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.UsAsciiUtil;
import net.officefloor.server.http.mock.MockStreamBufferPool;
import net.officefloor.server.http.parse.HttpRequestParser.HttpRequestParserMetaData;
import net.officefloor.server.stream.StreamBuffer;

/**
 * <p>
 * Ensures a request following another request on the connection is parsed
 * correctly, when it arrives over multiple reads.
 * <p>
 * The following request does not start at the beginning of the
 * {@link StreamBuffer}. Its first read provides only some of the bytes needed
 * to determine the method.
 * 
 * @author Daniel Sagenschneider
 */
public class FragmentedFollowingRequestHttpRequestParserTest {

	/**
	 * Ensure the method is from all the bytes sent, for each split of the request
	 * across two reads.
	 */
	@Test
	public void methodFromAllBytesSent() throws HttpException {
		for (String method : new String[] { "GET", "PUT", "POST", "HEAD", "DELETE", "OPTIONS", "XGET", "GEGET",
				"POPOST", "XXXXXXXGET" }) {
			final String request = method + " /following HTTP/1.1\n\n";
			for (int firstRead = 1; firstRead < method.length() + 3; firstRead++) {
				String scenario = " (" + method + " with first read of " + firstRead + " bytes)";

				HttpRequestParser parser = new HttpRequestParser(new HttpRequestParserMetaData(255, 1024, 1024));
				try (MockStreamBufferPool pool = new MockStreamBufferPool(() -> ByteBuffer.allocate(1024))) {
					StreamBuffer<ByteBuffer> buffer = pool.getPooledStreamBuffer();

					// Previous request on the connection
					buffer.write(UsAsciiUtil.convertToHttp("GET /previous HTTP/1.1\n\n"));
					parser.appendStreamBuffer(buffer);
					assertTrue(parser.parse(), "Should parse previous request");
					assertEquals("/previous", parser.getRequestURI().get(), "Incorrect previous request");

					// First read of the following request (same buffer)
					byte[] data = UsAsciiUtil.convertToHttp(request);
					buffer.write(data, 0, firstRead);
					assertFalse(parser.parse(), "Should require further bytes" + scenario);

					// Second read provides the rest of the request
					buffer.write(data, firstRead, data.length - firstRead);
					assertTrue(parser.parse(), "Should parse following request" + scenario);
					assertEquals(method, parser.getMethod().get().getName(), "Incorrect method" + scenario);
					assertEquals("/following", parser.getRequestURI().get(), "Incorrect request URI" + scenario);

					buffer.release();
				}
			}
		}
	}

}
