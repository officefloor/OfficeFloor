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
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import net.officefloor.frame.test.ThreadSafeClosure;
import net.officefloor.server.stream.FileCompleteCallback;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;
import net.officefloor.server.http.stream.TemporaryFiles;
import net.officefloor.server.stream.impl.ThreadLocalStreamBufferPool;

/**
 * Ensures a failure with a connection is contained to that connection, and the
 * resources of the connection are cleaned up.
 * 
 * @author Daniel Sagenschneider
 */
public class ConnectionFailureSocketManagerTest extends AbstractSocketManagerTester {

	@Override
	protected int getBufferSize() {
		return 4096;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		return new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	/**
	 * Ensure the configured send buffer size is used for the {@link Socket}
	 * (rather than the receive buffer size).
	 */
	@Test
	public void sendBufferSizeAsConfigured() throws Exception {

		// Capture the buffer sizes of the accepted socket
		// (tester configures the receive buffer four times the send buffer)
		ThreadSafeClosure<int[]> bufferSizes = new ThreadSafeClosure<>();
		this.tester = new SocketManagerTester(1);
		this.tester.<Integer>bindServerSocket(null, (socket) -> {
			try {
				bufferSizes.set(new int[] { socket.getReceiveBufferSize(), socket.getSendBufferSize() });
			} catch (SocketException ex) {
				bufferSizes.set(new int[] { -1, -1 });
			}
		}, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
		}, (socketServicer) -> (request, responseWriter) -> null);
		this.tester.start();

		try (Socket client = this.tester.getClient()) {
			this.threaded.waitForTrue(() -> bufferSizes.get() != null);
			int receiveBufferSize = bufferSizes.get()[0];
			int sendBufferSize = bufferSizes.get()[1];
			assertTrue(sendBufferSize < receiveBufferSize, "Send buffer (" + sendBufferSize
					+ ") configured smaller than receive buffer (" + receiveBufferSize + ")");
		}
	}

	/**
	 * <p>
	 * Ensure failure in writing the response of one connection does not lose the
	 * responses of other connections.
	 * <p>
	 * Responses written by other threads are handled together by the
	 * {@link Socket} listener thread. A failure with one response must not stop
	 * the remaining responses being sent.
	 */
	@Test
	public void responseFailureDoesNotLoseResponsesOfOtherConnections() throws Exception {

		// Server keeps requests being serviced
		// (third connection blocks the socket listener thread)
		AtomicInteger connectionCount = new AtomicInteger(0);
		ResponseWriter[] responseWriters = new ResponseWriter[3];
		CountDownLatch isListenerBlocked = new CountDownLatch(1);
		CountDownLatch releaseListener = new CountDownLatch(1);
		this.tester = new SocketManagerTester(1);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> {
			final int connection = connectionCount.incrementAndGet();
			return (buffer, bytesRead, isNewBuffer) -> {
				if (connection == 3) {
					// Block the socket listener (so responses are handled together)
					isListenerBlocked.countDown();
					try {
						releaseListener.await(10, TimeUnit.SECONDS);
					} catch (InterruptedException ex) {
						// carry on
					}
				} else {
					requestHandler.handleRequest(connection);
				}
			};
		}, (socketServicer) -> (request, responseWriter) -> {
			synchronized (responseWriters) {
				responseWriters[request] = responseWriter;
			}
			return null;
		});
		this.tester.start();

		try (Socket failingClient = this.tester.getClient();
				Socket otherClient = this.tester.getClient();
				Socket blockingClient = this.tester.getClient()) {

			// Request on each connection (in order)
			sendRequest(failingClient);
			this.threaded.waitForTrue(() -> {
				synchronized (responseWriters) {
					return responseWriters[1] != null;
				}
			});
			sendRequest(otherClient);
			this.threaded.waitForTrue(() -> {
				synchronized (responseWriters) {
					return responseWriters[2] != null;
				}
			});

			// Block the socket listener
			sendRequest(blockingClient);
			assertTrue(isListenerBlocked.await(10, TimeUnit.SECONDS), "Should block socket listener");

			// Write the responses (first fails in writing its header)
			ResponseWriter failingResponseWriter;
			ResponseWriter otherResponseWriter;
			synchronized (responseWriters) {
				failingResponseWriter = responseWriters[1];
				otherResponseWriter = responseWriters[2];
			}
			failingResponseWriter.write((head, pool) -> {
				throw new IllegalStateException("TEST FAILURE");
			}, null);
			otherResponseWriter.write(null, this.tester.createStreamBuffer(otherResponseWriter, 2));

			// Socket listener now handles both the responses
			releaseListener.countDown();

			// Should receive the response on the other connection
			try {
				assertEquals(2, otherClient.getInputStream().read(), "Incorrect response");
			} catch (SocketTimeoutException ex) {
				fail("Should receive response, even though response on another connection failed");
			}

			// Connection of failed response should be closed
			assertClosed(failingClient);
		}
	}

	/**
	 * Ensure notified the file was not written, on the client closing the
	 * connection before all the file is sent. Otherwise, the file is never closed.
	 */
	@Test
	public void notifyFileNotWrittenOnClientClosingConnection() throws Exception {
		this.doNotifyFileNotWrittenOnClientClosingConnectionTest();
	}

	/**
	 * Ensure notified the file is complete, on the client closing the secure
	 * connection before all the file is sent. Otherwise, the file is never closed.
	 */
	@Test
	public void notifyFileCompleteOnClientClosingSecureConnection() throws Exception {
		this.isSecure = true;
		this.doNotifyFileNotWrittenOnClientClosingConnectionTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doNotifyFileNotWrittenOnClientClosingConnectionTest() throws Exception {

		// File larger than can be sent without the client reading it
		FileChannel file = TemporaryFiles.getDefault().createTempFile("testFileNotWritten",
				new byte[16 * 1024 * 1024]);
		FileCompletion completion = new FileCompletion();

		// Server responds with the file
		CountDownLatch isResponseWritten = new CountDownLatch(1);
		this.tester = new SocketManagerTester(1);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			if (isResponseWritten.getCount() > 0) {
				requestHandler.handleRequest(1);
			}
		}, (socketServicer) -> (request, responseWriter) -> {
			responseWriter.write(null, responseWriter.getStreamBufferPool().getFileStreamBuffer(file, 0, -1, completion));
			isResponseWritten.countDown();
			return null;
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {

			// Request the file, reading only the start of it
			sendRequest(client);
			assertTrue(isResponseWritten.await(10, TimeUnit.SECONDS), "Should write response");
			assertEquals(0, client.getInputStream().read(), "Should receive start of file");
		}

		// Client closed the connection, so should be notified to close the file
		if (this.isSecure) {
			// Secure connection encrypts all the file ready to send, so file is complete
			completion.assertComplete(file);
		} else {
			completion.assertNotWritten(file);
		}
	}

	/**
	 * Ensure notified the file was not written, on the response being written
	 * after the client closed the connection. Otherwise, the file is never closed.
	 */
	@Test
	public void notifyFileNotWrittenOnResponseAfterConnectionClosed() throws Exception {
		this.doNotifyFileNotWrittenOnResponseAfterConnectionClosedTest();
	}

	/**
	 * Ensure notified the file was not written, on the response being written
	 * after the client closed the secure connection. Otherwise, the file is never
	 * closed.
	 */
	@Test
	public void notifyFileNotWrittenOnResponseAfterSecureConnectionClosed() throws Exception {
		this.isSecure = true;
		this.doNotifyFileNotWrittenOnResponseAfterConnectionClosedTest();
	}

	/**
	 * Undertakes the test.
	 */
	private void doNotifyFileNotWrittenOnResponseAfterConnectionClosedTest() throws Exception {

		// File for the response
		FileChannel file = TemporaryFiles.getDefault().createTempFile("testFileNotWritten", new byte[] { 1, 2, 3 });
		FileCompletion completion = new FileCompletion();

		// Server keeps the request being serviced
		ThreadSafeClosure<ResponseWriter> responseWriterClosure = new ThreadSafeClosure<>();
		CountDownLatch isConnectionClosed = new CountDownLatch(1);
		this.tester = new SocketManagerTester(1);
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			if (responseWriterClosure.get() == null) {
				requestHandler.handleRequest(1);
			}
		}, (socketServicer) -> (request, responseWriter) -> {
			responseWriterClosure.set(responseWriter);
			return () -> isConnectionClosed.countDown();
		});
		this.tester.start();

		try (Socket client = this.tester.getClient()) {
			sendRequest(client);
			this.threaded.waitForTrue(() -> responseWriterClosure.get() != null);
		}

		// Client closed the connection
		assertTrue(isConnectionClosed.await(10, TimeUnit.SECONDS), "Should close connection");
		assertFalse(completion.isComplete(), "File should not yet be complete");

		// Write the response with the file
		ResponseWriter responseWriter = responseWriterClosure.get();
		responseWriter.write(null, responseWriter.getStreamBufferPool().getFileStreamBuffer(file, 0, -1, completion));

		// Should be notified file not written
		completion.assertNotWritten(file);
	}

	/**
	 * Sends a request.
	 * 
	 * @param client Client {@link Socket}.
	 */
	private static void sendRequest(Socket client) throws IOException {
		client.getOutputStream().write(1);
		client.getOutputStream().flush();
	}

	/**
	 * Asserts the connection is closed by the server.
	 * 
	 * @param client Client {@link Socket}.
	 */
	private static void assertClosed(Socket client) throws IOException {
		client.setSoTimeout(5000);
		try {
			assertEquals(-1, client.getInputStream().read(), "Should close connection");
		} catch (SocketTimeoutException ex) {
			fail("Should close connection", ex);
		} catch (IOException ex) {
			// connection closed by server
		}
	}

	/**
	 * {@link FileCompleteCallback} capturing the completion.
	 */
	private static class FileCompletion implements FileCompleteCallback {

		/**
		 * Number of times completed.
		 */
		private int completeCount = 0;

		/**
		 * Indicates if written.
		 */
		private boolean isWritten = false;

		/**
		 * Indicates if complete.
		 * 
		 * @return <code>true</code> if complete.
		 */
		private synchronized boolean isComplete() {
			return this.completeCount > 0;
		}

		/**
		 * Asserts notified the once that the file was not written.
		 * 
		 * @param file {@link FileChannel}.
		 */
		private synchronized void assertNotWritten(FileChannel file) throws Exception {
			this.assertComplete(file);
			assertFalse(this.isWritten, "File should not be written");
		}

		/**
		 * Asserts notified the once that the file is complete.
		 * 
		 * @param file {@link FileChannel}.
		 */
		private synchronized void assertComplete(FileChannel file) throws Exception {
			long endTime = System.currentTimeMillis() + 5000;
			while (this.completeCount == 0) {
				long waitTime = endTime - System.currentTimeMillis();
				assertTrue(waitTime > 0, "Should be notified that file is complete (so file may be closed)");
				this.wait(waitTime);
			}
			assertEquals(1, this.completeCount, "Should only be notified the once");
			assertFalse(file.isOpen(), "File should be closed");
		}

		/*
		 * ================== FileCompleteCallback ==================
		 */

		@Override
		public synchronized void complete(FileChannel file, boolean isWritten) throws IOException {
			this.completeCount++;
			this.isWritten = isWritten;
			file.close();
			this.notifyAll();
		}
	}

}
