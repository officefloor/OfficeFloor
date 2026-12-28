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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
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
 * Ensures idle connections are closed.
 * <p>
 * Otherwise, clients that open connections and then do nothing further keep the
 * connections (and their {@link StreamBuffer} instances) without limit.
 * <p>
 * The tests control the time, so do not wait for the idle timeout.
 * 
 * @author Daniel Sagenschneider
 */
public class IdleTimeoutSocketManagerTest extends AbstractSocketManagerTester {

	/**
	 * Idle timeout in seconds.
	 */
	private static final long IDLE_TIMEOUT = 60;

	@Override
	protected int getBufferSize() {
		return 4096;
	}

	@Override
	protected long getIdleTimeout() {
		return IDLE_TIMEOUT;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		return new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	/**
	 * Ensure close the connection on the client never sending data.
	 */
	@Test
	public void closeConnectionNeverSendingData() throws Exception {
		AtomicInteger connectionCount = this.startRespondingServer();
		try (Socket client = this.tester.getClient()) {

			// Wait for the server to have the connection
			this.threaded.waitForTrue(() -> connectionCount.get() == 1);

			// Never sends data
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);
			assertClosed(client);
		}
	}

	/**
	 * Ensure the connection is not closed before the idle timeout, and is closed
	 * at the idle timeout after its last request.
	 */
	@Test
	public void closeConnectionIdleAfterRequest() throws Exception {
		this.doCloseConnectionIdleAfterRequestTest();
	}

	/**
	 * Ensure the secure connection is not closed before the idle timeout, and is
	 * closed at the idle timeout after its last request.
	 */
	@Test
	public void closeSecureConnectionIdleAfterRequest() throws Exception {
		this.isSecure = true;
		this.doCloseConnectionIdleAfterRequestTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doCloseConnectionIdleAfterRequestTest() throws Exception {
		this.startRespondingServer();
		try (Socket client = this.tester.getClient()) {

			// Undertake a request
			doRequest(client);

			// Just before the idle timeout, should still be able to make a request
			for (int i = 0; i < 3; i++) {
				this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT - 1);
				doRequest(client);
			}

			// No further requests for the idle timeout
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);
			assertClosed(client);
		}
	}

	/**
	 * Ensure close the connection on the client sending only part of a request.
	 */
	@Test
	public void closeConnectionWithPartialRequest() throws Exception {

		// Server never has a request from the data
		this.tester = new SocketManagerTester(1);
		ThreadSafeClosure<Boolean> isDataReceived = new ThreadSafeClosure<>(false);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			// part of a request, so no request to handle
			isDataReceived.set(true);
		}, (socketServicer) -> (request, responseWriter) -> {
			fail("Should be no request");
			return null;
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Send part of a request
			client.getOutputStream().write(1);
			client.getOutputStream().flush();
			this.threaded.waitForTrue(() -> isDataReceived.get());

			// Nothing further
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);
			assertClosed(client);
		}
	}

	/**
	 * Ensure the connection is kept open while a request is being serviced, even
	 * if servicing takes longer than the idle timeout.
	 */
	@Test
	public void keepConnectionWhileRequestBeingServiced() throws Exception {

		// Server keeps the request being serviced
		this.tester = new SocketManagerTester(1);
		Queue<ResponseWriter> responseWriters = new ConcurrentLinkedQueue<>();
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			for (int i = 0; i < bytesRead; i++) {
				requestHandler.handleRequest(1);
			}
		}, (socketServicer) -> (request, responseWriter) -> {
			responseWriters.add(responseWriter);
			return null;
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Send the request
			client.getOutputStream().write(1);
			client.getOutputStream().flush();
			this.threaded.waitForTrue(() -> responseWriters.size() == 1);

			// Take much longer than the idle timeout to service the request
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT * 10);

			// Should still receive the response
			ResponseWriter responseWriter = responseWriters.poll();
			responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 1));
			assertEquals(1, client.getInputStream().read(), "Should receive response");

			// Then closed once idle
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);
			assertClosed(client);
		}
	}

	/**
	 * Ensure close the connection on the client not reading the responses.
	 */
	@Test
	public void closeConnectionNotReadingResponses() throws Exception {

		// Server provides response larger than the socket can take
		final int RESPONSE_SIZE = 16 * 1024 * 1024;
		this.tester = new SocketManagerTester(1);
		ThreadSafeClosure<RequestHandler<?>> requestHandlerClosure = new ThreadSafeClosure<>();
		ThreadSafeClosure<Boolean> isResponseWritten = new ThreadSafeClosure<>(false);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			requestHandlerClosure.set(requestHandler);
			return (buffer, bytesRead, isNewBuffer) -> {
				for (int i = 0; i < bytesRead; i++) {
					requestHandler.handleRequest(1);
				}
			};
		}, (socketServicer) -> (request, responseWriter) -> {
			StreamBufferPool<ByteBuffer> pool = responseWriter.getStreamBufferPool();
			StreamBuffer<ByteBuffer> head = pool.getPooledStreamBuffer();
			StreamBuffer<ByteBuffer> buffer = head;
			for (int i = 0; i < RESPONSE_SIZE; i++) {
				if (!buffer.write((byte) 1)) {
					buffer.next = pool.getPooledStreamBuffer();
					buffer = buffer.next;
					buffer.write((byte) 1);
				}
			}
			responseWriter.write(null, head);
			isResponseWritten.set(true);
			return null;
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Send the request
			client.getOutputStream().write(1);
			client.getOutputStream().flush();

			// Wait until the server is not able to send further of the response
			// (stops reading requests while waiting on client to read the response)
			this.threaded.waitForTrue(() -> isResponseWritten.get());
			this.threaded.waitForTrue(() -> !requestHandlerClosure.get().isReadingInput());

			// Client does not read the response for the idle timeout
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);

			// Connection should be closed, so not receive all of the response
			client.setSoTimeout(5000);
			InputStream input = client.getInputStream();
			byte[] data = new byte[64 * 1024];
			long totalBytes = 0;
			try {
				for (int bytesRead = input.read(data); bytesRead > 0; bytesRead = input.read(data)) {
					totalBytes += bytesRead;
				}
			} catch (SocketTimeoutException ex) {
				fail("Should close connection (received " + totalBytes + " bytes)", ex);
			} catch (IOException ex) {
				// connection reset, as closed with response still to send
			}
			assertTrue(totalBytes < RESPONSE_SIZE, "Should close connection before sending all of response");
		}
	}

	/**
	 * Ensure close the connection on the client not closing it, after being
	 * notified there are no further responses.
	 */
	@Test
	public void closeConnectionNotClosedByClientAfterResponses() throws Exception {

		// Server closes connection after the response
		this.tester = new SocketManagerTester(1);
		ThreadSafeClosure<Boolean> isClosing = new ThreadSafeClosure<>(false);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			if (!isClosing.get()) {
				requestHandler.handleRequest(1);
				requestHandler.closeConnectionAfterResponses();
				isClosing.set(true);
			}
		}, (socketServicer) -> (request, responseWriter) -> {
			responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 1));
			return null;
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Undertake request, with notification of no further responses
			OutputStream output = client.getOutputStream();
			output.write(1);
			output.flush();
			assertEquals(1, client.getInputStream().read(), "Should receive response");
			assertEquals(-1, client.getInputStream().read(), "Should be no further responses");

			// Client does not close the connection for the idle timeout
			this.currentTimeSeconds.addAndGet(IDLE_TIMEOUT);

			// Server should close the connection, even though client keeps sending data
			long endTime = System.currentTimeMillis() + 5000;
			try {
				while (System.currentTimeMillis() < endTime) {
					output.write(new byte[1024]);
					output.flush();
				}
				fail("Should close connection, even though client continues to send data");
			} catch (IOException ex) {
				// connection closed by server
			}
		}
	}

	/**
	 * Starts the server that responds to each byte with a byte.
	 * 
	 * @return Number of connections accepted by the server.
	 */
	private AtomicInteger startRespondingServer() throws IOException {
		AtomicInteger connectionCount = new AtomicInteger(0);
		this.tester = new SocketManagerTester(1);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			connectionCount.incrementAndGet();
			return (buffer, bytesRead, isNewBuffer) -> {
				for (int i = 0; i < bytesRead; i++) {
					requestHandler.handleRequest(1);
				}
			};
		}, (socketServicer) -> (request, responseWriter) -> {
			responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 1));
			return null;
		});
		this.tester.start();
		return connectionCount;
	}

	/**
	 * Undertakes a request, ensuring the response is received.
	 * 
	 * @param client Client {@link Socket}.
	 */
	private static void doRequest(Socket client) throws IOException {
		client.getOutputStream().write(1);
		client.getOutputStream().flush();
		assertEquals(1, client.getInputStream().read(), "Should receive response (connection should be open)");
	}

	/**
	 * Asserts the connection is closed by the server.
	 * 
	 * @param client Client {@link Socket}.
	 */
	private static void assertClosed(Socket client) throws IOException {
		client.setSoTimeout(5000);
		try {
			assertEquals(-1, client.getInputStream().read(), "Should close idle connection");
		} catch (SocketTimeoutException ex) {
			fail("Should close idle connection", ex);
		} catch (IOException ex) {
			// connection closed by server
		}
	}

}
