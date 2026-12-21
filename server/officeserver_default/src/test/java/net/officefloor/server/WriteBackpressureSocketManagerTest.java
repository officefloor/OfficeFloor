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

package net.officefloor.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.test.ThreadSafeClosure;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;
import net.officefloor.server.stream.impl.ThreadLocalStreamBufferPool;

/**
 * <p>
 * Ensures requests stop being read from a connection while the client is not
 * reading the responses.
 * <p>
 * Otherwise, a client that sends requests without reading the responses has the
 * responses queue in memory without limit.
 * 
 * @author Daniel Sagenschneider
 */
public class WriteBackpressureSocketManagerTest extends AbstractSocketManagerTester {

	/**
	 * Size of each response.
	 */
	private static final int RESPONSE_SIZE = 1024 * 1024;

	/**
	 * Maximum number of requests to send without reading the responses. Their
	 * responses are well beyond what the {@link Socket} buffers can hold.
	 */
	private static final int MAX_REQUESTS = 32;

	@Override
	protected int getBufferSize() {
		return 4096;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		return new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	/**
	 * Ensure stop reading requests while the client is not reading the responses.
	 */
	@Test
	public void stopReadingRequestsWhileClientNotReadingResponses() throws Exception {
		this.doStopReadingRequestsWhileClientNotReadingResponsesTest();
	}

	/**
	 * Ensure stop reading requests while the client is not reading the responses
	 * of the secure connection.
	 */
	@Test
	public void secureStopReadingRequestsWhileClientNotReadingResponses() throws Exception {
		this.isSecure = true;
		this.doStopReadingRequestsWhileClientNotReadingResponsesTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doStopReadingRequestsWhileClientNotReadingResponsesTest() throws Exception {
		this.tester = new SocketManagerTester(1);

		// Bind to server socket (each byte is a request)
		ThreadSafeClosure<RequestHandler<?>> requestHandlerClosure = new ThreadSafeClosure<>();
		AtomicInteger handledRequestCount = new AtomicInteger(0);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			requestHandlerClosure.set(requestHandler);
			return (buffer, bytesRead, isNewBuffer) -> {
				for (int i = 0; i < bytesRead; i++) {
					requestHandler.handleRequest(handledRequestCount.get());
				}
			};
		}, (socketServicer) -> (request, responseWriter) -> {

			// Respond immediately with large response (identifying the request)
			StreamBufferPool<ByteBuffer> pool = responseWriter.getStreamBufferPool();
			StreamBuffer<ByteBuffer> head = pool.getPooledStreamBuffer();
			StreamBuffer<ByteBuffer> buffer = head;
			byte value = (byte) request.intValue();
			for (int i = 0; i < RESPONSE_SIZE; i++) {
				if (!buffer.write(value)) {
					buffer.next = pool.getPooledStreamBuffer();
					buffer = buffer.next;
					buffer.write(value);
				}
			}
			responseWriter.write(null, head);
			handledRequestCount.incrementAndGet();
			return null;
		});

		this.tester.start();

		try (Socket client = this.tester.getClient()) {
			OutputStream outputStream = client.getOutputStream();
			this.threaded.waitForTrue(() -> requestHandlerClosure.get() != null);

			// Send requests without reading the responses
			int sentRequestCount = 0;
			boolean isStoppedReading = false;
			while ((!isStoppedReading) && (sentRequestCount < MAX_REQUESTS)) {

				// Send the request
				outputStream.write(1);
				outputStream.flush();
				sentRequestCount++;

				// Wait until the request is handled, or no longer reading requests
				final int expectedHandledCount = sentRequestCount;
				this.threaded.waitForTrue(() -> (handledRequestCount.get() == expectedHandledCount)
						|| (!requestHandlerClosure.get().isReadingInput()));
				isStoppedReading = !requestHandlerClosure.get().isReadingInput();
			}

			// Responses can not be sent, so should stop reading requests
			int handledCountOnStop = handledRequestCount.get();
			assertFalse(sentRequestCount >= MAX_REQUESTS,
					"Should stop reading requests while client is not reading the responses (" + handledCountOnStop
							+ " responses of " + RESPONSE_SIZE + " bytes queued)");

			// Further requests should not be read
			outputStream.write(1);
			outputStream.flush();
			sentRequestCount++;
			Thread.sleep(100);
			assertEquals(handledCountOnStop, handledRequestCount.get(),
					"Should not handle further requests until client reads the responses");

			// Client now reads the responses (allowing the remaining requests to be read)
			InputStream inputStream = client.getInputStream();
			byte[] response = new byte[RESPONSE_SIZE];
			for (int request = 0; request < sentRequestCount; request++) {
				assertEquals(RESPONSE_SIZE, inputStream.readNBytes(response, 0, RESPONSE_SIZE),
						"Should receive all of response " + request);
				for (int i = 0; i < RESPONSE_SIZE; i++) {
					if (response[i] != (byte) request) {
						assertEquals((byte) request, response[i], "Incorrect byte " + i + " for response " + request);
					}
				}
			}

			// All requests handled, and again reading requests
			assertEquals(sentRequestCount, handledRequestCount.get(), "Should handle all requests");
			this.threaded.waitForTrue(() -> requestHandlerClosure.get().isReadingInput());
		}
	}

}
