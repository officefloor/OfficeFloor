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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.api.manage.ProcessManager;
import net.officefloor.server.http.mock.MockStreamBufferPool;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;
import net.officefloor.server.stream.impl.ThreadLocalStreamBufferPool;

/**
 * <p>
 * Ensures the {@link StreamBuffer} instances containing a request are not
 * released on the client closing the connection, while the request is still
 * being serviced.
 * <p>
 * Cancelling the {@link ProcessManager} does not stop a function that is
 * already running. Therefore, the request may continue to read its bytes after
 * the connection is closed. Should the {@link StreamBuffer} be released, it is
 * re-used from the {@link StreamBufferPool} by another connection and the
 * request reads the other connection's bytes.
 * <p>
 * The {@link StreamBuffer} instances are released once the request writes its
 * response (which is discarded, as the connection is closed).
 *
 * @author Daniel Sagenschneider
 */
public class TerminatedConnectionRequestBufferSocketManagerTest extends AbstractSocketManagerTester {

	/**
	 * Size of the request.
	 */
	private static final int REQUEST_SIZE = 16;

	/**
	 * Indicates whether to use the {@link MockStreamBufferPool} to ensure all
	 * {@link StreamBuffer} instances are released. Otherwise, pools as per
	 * production so that released {@link StreamBuffer} instances are re-used.
	 */
	private boolean isCheckBuffersReleased = false;

	@Override
	protected int getBufferSize() {
		return 4096;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		return this.isCheckBuffersReleased ? new MockStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize))
				: new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	@Override
	protected void handleCompletion(StreamBufferPool<ByteBuffer> bufferPool) {
		if (this.isCheckBuffersReleased) {
			((MockStreamBufferPool) bufferPool).assertAllBuffersReturned();
		}
	}

	/**
	 * Ensure request keeps its bytes after the client closes the connection.
	 */
	@Test
	public void requestBytesKeptAfterClientCloses() throws Exception {
		this.doRequestBytesKeptAfterClientClosesTest();
	}

	/**
	 * Ensure request keeps its decrypted bytes after the client closes the secure
	 * connection.
	 */
	@Test
	public void secureRequestBytesKeptAfterClientCloses() throws Exception {
		this.isSecure = true;
		this.doRequestBytesKeptAfterClientClosesTest();
	}

	/**
	 * Ensure all {@link StreamBuffer} instances are released once the request of
	 * the closed connection writes its response.
	 */
	@Test
	public void buffersReleasedOnceRequestOfClosedConnectionResponds() throws Exception {
		this.isCheckBuffersReleased = true;
		this.doRequestBytesKeptAfterClientClosesTest();
	}

	/**
	 * Ensure all {@link StreamBuffer} instances are released once the request of
	 * the closed secure connection writes its response.
	 */
	@Test
	public void secureBuffersReleasedOnceRequestOfClosedConnectionResponds() throws Exception {
		this.isSecure = true;
		this.isCheckBuffersReleased = true;
		this.doRequestBytesKeptAfterClientClosesTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doRequestBytesKeptAfterClientClosesTest() throws Exception {
		this.tester = new SocketManagerTester(1);

		// State of the server (only accessed by the single socket listener thread)
		AtomicInteger connectionCount = new AtomicInteger(0);
		@SuppressWarnings("unchecked")
		StreamBuffer<ByteBuffer>[] firstRequestBuffer = new StreamBuffer[1];
		ResponseWriter[] firstRequestWriter = new ResponseWriter[1];
		CountDownLatch isFirstRequestReceived = new CountDownLatch(1);
		CountDownLatch isFirstRequestCancelled = new CountDownLatch(1);
		CountDownLatch isFirstRequestResponded = new CountDownLatch(1);

		// Bind to server socket
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			final int connection = connectionCount.incrementAndGet();
			return (buffer, bytesRead, isNewBuffer) -> {
				if (connection == 1) {
					// Request on first connection
					firstRequestBuffer[0] = buffer;
					requestHandler.handleRequest(1);
				} else {
					// Request on another connection
					requestHandler.handleRequest(2);
				}
			};
		}, (socketServicer) -> (request, responseWriter) -> {
			switch (request) {
			case 1:
				// First request is still being serviced (writes its response later)
				firstRequestWriter[0] = responseWriter;
				isFirstRequestReceived.countDown();

				// Cancelled on the client closing the connection.
				// However, as a running function, continues on being serviced.
				return () -> isFirstRequestCancelled.countDown();

			case 2:
				// Request on other connection has arrived.
				// First request (of closed connection) now reads its bytes.
				ByteBuffer firstRequestBytes = firstRequestBuffer[0].pooledBuffer;
				StreamBuffer<ByteBuffer> response = responseWriter.getStreamBufferPool().getPooledStreamBuffer();
				for (int i = 0; i < REQUEST_SIZE; i++) {
					response.write(firstRequestBytes.get(i));
				}

				// Provide the bytes read by the first request to the other connection
				// (as not able to respond on the closed connection)
				responseWriter.write(null, response);

				// First request completes by writing its response.
				// The response is discarded, as the connection is closed.
				ResponseWriter writer = firstRequestWriter[0];
				writer.write(null, this.tester.createStreamBuffer(writer, 1));
				isFirstRequestResponded.countDown();
				break;

			default:
				fail("Invalid request " + request);
			}
			return null;
		});

		this.tester.start();

		// Bytes of the requests
		byte[] firstRequest = new byte[REQUEST_SIZE];
		Arrays.fill(firstRequest, (byte) 'A');
		byte[] otherConnectionRequest = new byte[REQUEST_SIZE];
		Arrays.fill(otherConnectionRequest, (byte) 'Z');

		// Send the first request
		Socket client = this.tester.getClient();
		try {
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(firstRequest);
			outputStream.flush();
			assertTrue(isFirstRequestReceived.await(3, TimeUnit.SECONDS), "Should receive first request");
		} finally {
			// Close connection while the first request is still being serviced
			client.close();
		}
		assertTrue(isFirstRequestCancelled.await(3, TimeUnit.SECONDS), "Should cancel on closing connection");

		// Send request on another connection (allowing re-use of released buffers)
		try (Socket otherClient = this.tester.getClient()) {
			OutputStream otherOutputStream = otherClient.getOutputStream();
			otherOutputStream.write(otherConnectionRequest);
			otherOutputStream.flush();

			// First request should have read its own bytes
			byte[] bytesReadByFirstRequest = otherClient.getInputStream().readNBytes(REQUEST_SIZE);
			assertEquals(new String(firstRequest), new String(bytesReadByFirstRequest),
					"First request should read its own bytes (and not bytes of another connection)");
		}
		assertTrue(isFirstRequestResponded.await(3, TimeUnit.SECONDS), "First request should respond");
	}

}
