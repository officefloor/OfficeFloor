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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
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

	/**
	 * {@link SocketServicer} where each byte is a request. As per the
	 * {@link SocketServicer} contract, it only handles requests while reading input
	 * and continues with the data it already has on being resumed.
	 */
	private static class PipelineSocketServicer implements SocketServicer<Integer> {

		private final RequestHandler<Integer> requestHandler;

		private final AtomicInteger handledRequestCount;

		/**
		 * Number of requests read that are yet to be handled. Only accessed by the
		 * socket {@link Thread}.
		 */
		private int unhandledRequestCount = 0;

		private PipelineSocketServicer(RequestHandler<Integer> requestHandler, AtomicInteger handledRequestCount) {
			this.requestHandler = requestHandler;
			this.handledRequestCount = handledRequestCount;
		}

		private void handleRequests() throws java.io.IOException {
			while ((this.unhandledRequestCount > 0) && this.requestHandler.isReadingInput()) {
				this.unhandledRequestCount--;
				this.requestHandler.handleRequest(this.handledRequestCount.getAndIncrement());
			}
		}

		@Override
		public void service(StreamBuffer<ByteBuffer> readBuffer, long bytesRead, boolean isNewBuffer)
				throws java.io.IOException {
			this.unhandledRequestCount += bytesRead;
			this.handleRequests();
		}

		@Override
		public void resume() throws java.io.IOException {
			this.handleRequests();
		}

		@Override
		public void release() {
			// nothing to release
		}
	}

	/**
	 * Ensure stop handling the pipelined requests already read while the client is
	 * not reading the responses.
	 */
	@Test
	public void stopHandlingPipelinedRequestsWhileClientNotReadingResponses() throws Exception {
		this.doStopHandlingPipelinedRequestsWhileClientNotReadingResponsesTest();
	}

	/**
	 * Ensure stop handling the pipelined requests already read while the client is
	 * not reading the responses of the secure connection.
	 */
	@Test
	public void secureStopHandlingPipelinedRequestsWhileClientNotReadingResponses() throws Exception {
		this.isSecure = true;
		this.doStopHandlingPipelinedRequestsWhileClientNotReadingResponsesTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doStopHandlingPipelinedRequestsWhileClientNotReadingResponsesTest() throws Exception {
		this.tester = new SocketManagerTester(1);

		final int PIPELINED_REQUEST_COUNT = 500;
		final int PIPELINED_RESPONSE_SIZE = 100 * 1024;
		final int MAX_QUEUED_RESPONSES = 100;

		// Bind to server socket (each byte is a request)
		AtomicInteger handledRequestCount = new AtomicInteger(0);
		this.tester.<Integer>bindServerSocket(null, null,
				(requestHandler) -> new PipelineSocketServicer(requestHandler, handledRequestCount),
				(socketServicer) -> (request, responseWriter) -> {

					// Respond immediately with large response (identifying the request)
					StreamBufferPool<ByteBuffer> pool = responseWriter.getStreamBufferPool();
					StreamBuffer<ByteBuffer> head = pool.getPooledStreamBuffer();
					StreamBuffer<ByteBuffer> buffer = head;
					byte value = (byte) request.intValue();
					for (int i = 0; i < PIPELINED_RESPONSE_SIZE; i++) {
						if (!buffer.write(value)) {
							buffer.next = pool.getPooledStreamBuffer();
							buffer = buffer.next;
							buffer.write(value);
						}
					}
					responseWriter.write(null, head);
					return null;
				});

		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Send the pipelined requests together (without reading the responses)
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(new byte[PIPELINED_REQUEST_COUNT]);
			outputStream.flush();

			// Wait until no further requests are being handled
			int handledCount = -1;
			while (handledCount != handledRequestCount.get()) {
				handledCount = handledRequestCount.get();
				Thread.sleep(300);
			}

			// Responses can not be sent, so should stop handling the requests
			assertTrue(handledCount > 0, "Should handle some requests");
			assertTrue(handledCount <= MAX_QUEUED_RESPONSES,
					"Should stop handling requests while client is not reading the responses (" + handledCount
							+ " requests handled with responses of " + PIPELINED_RESPONSE_SIZE + " bytes)");

			// Client now reads the responses (allowing the remaining requests to be handled)
			InputStream inputStream = client.getInputStream();
			byte[] response = new byte[PIPELINED_RESPONSE_SIZE];
			for (int request = 0; request < PIPELINED_REQUEST_COUNT; request++) {
				assertEquals(PIPELINED_RESPONSE_SIZE, inputStream.readNBytes(response, 0, PIPELINED_RESPONSE_SIZE),
						"Should receive all of response " + request);
				for (int i = 0; i < PIPELINED_RESPONSE_SIZE; i++) {
					if (response[i] != (byte) request) {
						assertEquals((byte) request, response[i], "Incorrect byte " + i + " for response " + request);
					}
				}
			}
			assertEquals(PIPELINED_REQUEST_COUNT, handledRequestCount.get(), "Should handle all requests");
		}
	}

	/**
	 * Ensure no more than the maximum active requests are being serviced from the
	 * pipelined requests already read.
	 */
	@Test
	public void limitActivePipelinedRequests() throws Exception {
		this.doLimitActivePipelinedRequestsTest();
	}

	/**
	 * Ensure no more than the maximum active requests are being serviced from the
	 * pipelined requests already read from the secure connection.
	 */
	@Test
	public void secureLimitActivePipelinedRequests() throws Exception {
		this.isSecure = true;
		this.doLimitActivePipelinedRequestsTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doLimitActivePipelinedRequestsTest() throws Exception {
		this.tester = new SocketManagerTester(1);

		// Maximum active requests configured by the tester
		final int MAX_ACTIVE_REQUESTS = 10;
		final int PIPELINED_REQUEST_COUNT = 95;

		// Bind to server socket (each byte is a request)
		AtomicInteger handledRequestCount = new AtomicInteger(0);
		Queue<ResponseWriter> responseWriters = new ConcurrentLinkedQueue<>();
		this.tester.<Integer>bindServerSocket(null, null,
				(requestHandler) -> new PipelineSocketServicer(requestHandler, handledRequestCount),
				(socketServicer) -> (request, responseWriter) -> {
					// Request continues to be serviced (response written later)
					responseWriters.add(responseWriter);
					return null;
				});

		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Send the pipelined requests together
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(new byte[PIPELINED_REQUEST_COUNT]);
			outputStream.flush();

			// Respond to the requests, ensuring never more than maximum are active
			InputStream inputStream = client.getInputStream();
			int respondedCount = 0;
			while (respondedCount < PIPELINED_REQUEST_COUNT) {

				// Wait for the next active requests
				final int expectedActive = Math.min(MAX_ACTIVE_REQUESTS, PIPELINED_REQUEST_COUNT - respondedCount);
				this.threaded.waitForTrue(() -> responseWriters.size() >= expectedActive);

				// Ensure no further requests become active
				Thread.sleep(50);
				assertEquals(expectedActive, responseWriters.size(),
						"Should be no more than maximum active requests (after " + respondedCount + " responses)");

				// Respond to the active requests (allowing further requests to be handled)
				for (int i = 0; i < expectedActive; i++) {
					ResponseWriter responseWriter = responseWriters.poll();
					responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, (byte) respondedCount));
					respondedCount++;
				}
			}

			// Ensure receive all responses in order
			for (int i = 0; i < PIPELINED_REQUEST_COUNT; i++) {
				assertEquals(i, inputStream.read(), "Incorrect response");
			}
			assertEquals(PIPELINED_REQUEST_COUNT, handledRequestCount.get(), "Should handle all requests");
		}
	}

}
