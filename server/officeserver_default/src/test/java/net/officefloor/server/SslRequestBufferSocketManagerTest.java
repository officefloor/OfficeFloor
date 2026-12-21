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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.SSLEngine;

import org.junit.jupiter.api.Test;

import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;
import net.officefloor.server.stream.impl.ThreadLocalStreamBufferPool;

/**
 * <p>
 * Ensures the {@link StreamBuffer} instances containing the decrypted bytes of
 * a request are not released while the request is still being serviced.
 * <p>
 * The {@link SocketServicer} (and the requests it creates) continue to reference
 * the {@link StreamBuffer} after being provided the decrypted bytes. Therefore,
 * the {@link StreamBuffer} must not be released back to the
 * {@link StreamBufferPool} until the requests with bytes in it have responded.
 * Otherwise, the {@link StreamBuffer} is re-used (possibly by another
 * connection) and the request reads another request's bytes.
 *
 * @author Daniel Sagenschneider
 */
public class SslRequestBufferSocketManagerTest extends AbstractSocketManagerTester {

	/**
	 * Size of each part of the request (each sent as separate TLS record).
	 */
	private static final int PART_SIZE = 16;

	public SslRequestBufferSocketManagerTest() {
		this.isSecure = true;
	}

	@Override
	protected int getBufferSize() {
		return 4096;
	}

	@Override
	protected StreamBufferPool<ByteBuffer> createStreamBufferPool(int bufferSize) {
		// Pool as per production, so released buffers are re-used
		return new ThreadLocalStreamBufferPool(() -> ByteBuffer.allocateDirect(bufferSize), 10, 10);
	}

	/**
	 * Ensure a request sent in two TLS records has the bytes of the second record
	 * appended to the bytes of the first record. The bytes of the first record must
	 * still be available on receiving the second record (as would be the case for
	 * HTTP headers in the first record and the HTTP entity in the second).
	 */
	@Test
	public void requestAcrossTlsRecords() throws Exception {
		this.tester = new SocketManagerTester(1);

		// State of the server
		@SuppressWarnings("unchecked")
		StreamBuffer<ByteBuffer>[] firstPartBuffer = new StreamBuffer[1];
		AtomicInteger partCount = new AtomicInteger(0);
		CountDownLatch isFirstPartReceived = new CountDownLatch(1);

		// Bind to server socket
		this.tester.<Integer>bindServerSocket(null, null, (requestHandler) -> (buffer, bytesRead, isNewBuffer) -> {
			assertEquals(PART_SIZE, bytesRead, "Should be provided the bytes of the TLS record");
			switch (partCount.incrementAndGet()) {
			case 1:
				// First part of request, so wait on remaining of request
				assertTrue(isNewBuffer, "First part should be in new buffer");
				assertEquals(PART_SIZE, buffer.pooledBuffer.position(), "Incorrect first part position");
				firstPartBuffer[0] = buffer;
				isFirstPartReceived.countDown();
				break;
			case 2:
				// Second part of request, so now have the full request
				assertFalse(isNewBuffer, "Second part should be appended to first part");
				assertSame(firstPartBuffer[0], buffer, "Second part should be appended to buffer of first part");
				assertEquals(2 * PART_SIZE, buffer.pooledBuffer.position(), "Incorrect second part position");
				requestHandler.handleRequest(1);
				break;
			default:
				fail("Should only be two parts");
			}
		}, (socketServicer) -> (request, responseWriter) -> {

			// Respond with the bytes of the request (from the first part's buffer)
			ByteBuffer requestBytes = firstPartBuffer[0].pooledBuffer;
			StreamBuffer<ByteBuffer> response = responseWriter.getStreamBufferPool().getPooledStreamBuffer();
			for (int i = 0; i < (2 * PART_SIZE); i++) {
				response.write(requestBytes.get(i));
			}
			responseWriter.write(null, response);
			return null;
		});

		this.tester.start();

		// Parts of the request
		byte[] firstPart = new byte[PART_SIZE];
		Arrays.fill(firstPart, (byte) 'A');
		byte[] secondPart = new byte[PART_SIZE];
		Arrays.fill(secondPart, (byte) 'B');

		try (Socket client = this.tester.getClient()) {

			// Send the first part (flush sends it in its own TLS record)
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(firstPart);
			outputStream.flush();
			assertTrue(isFirstPartReceived.await(3, TimeUnit.SECONDS), "Should receive first part");

			// Send the second part (in another TLS record)
			outputStream.write(secondPart);
			outputStream.flush();

			// Should respond with the full request
			byte[] response = client.getInputStream().readNBytes(2 * PART_SIZE);
			assertEquals(new String(firstPart) + new String(secondPart), new String(response),
					"Bytes of first TLS record should be kept on receiving second TLS record");
		}
	}

	/**
	 * Ensure a request still being serviced continues to have its bytes, even after
	 * further TLS records are received. This includes TLS records of another
	 * connection, which would otherwise re-use the released {@link StreamBuffer}.
	 */
	@Test
	public void requestBytesKeptWhileServicingRequest() throws Exception {
		this.tester = new SocketManagerTester(1);

		// State of the server (only accessed by the single socket listener thread)
		AtomicInteger connectionCount = new AtomicInteger(0);
		@SuppressWarnings("unchecked")
		StreamBuffer<ByteBuffer>[] firstRequestBuffer = new StreamBuffer[1];
		ResponseWriter[] firstRequestWriter = new ResponseWriter[1];
		CountDownLatch isFirstRequestReceived = new CountDownLatch(1);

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
				break;

			case 2:
				// Request on other connection has arrived
				responseWriter.write(null, this.tester.createStreamBuffer(responseWriter, 2));

				// First request now reads its bytes to write its response
				ByteBuffer firstRequestBytes = firstRequestBuffer[0].pooledBuffer;
				ResponseWriter writer = firstRequestWriter[0];
				StreamBuffer<ByteBuffer> response = writer.getStreamBufferPool().getPooledStreamBuffer();
				for (int i = 0; i < PART_SIZE; i++) {
					response.write(firstRequestBytes.get(i));
				}
				writer.write(null, response);
				break;

			default:
				fail("Invalid request " + request);
			}
			return null;
		});

		this.tester.start();

		// Bytes of the requests
		byte[] firstRequest = new byte[PART_SIZE];
		Arrays.fill(firstRequest, (byte) 'A');
		byte[] otherConnectionRequest = new byte[PART_SIZE];
		Arrays.fill(otherConnectionRequest, (byte) 'Z');

		try (Socket client = this.tester.getClient()) {

			// Send the first request
			OutputStream outputStream = client.getOutputStream();
			outputStream.write(firstRequest);
			outputStream.flush();
			assertTrue(isFirstRequestReceived.await(3, TimeUnit.SECONDS), "Should receive first request");

			// Send request on another connection (allowing re-use of released buffers)
			try (Socket otherClient = this.tester.getClient()) {
				OutputStream otherOutputStream = otherClient.getOutputStream();
				otherOutputStream.write(otherConnectionRequest);
				otherOutputStream.flush();
				assertEquals(2, otherClient.getInputStream().read(), "Incorrect response on other connection");

				// First request should respond with its own bytes
				byte[] firstResponse = client.getInputStream().readNBytes(PART_SIZE);
				assertEquals(new String(firstRequest), new String(firstResponse),
						"First request should read its own bytes (and not the " + SSLEngine.class.getSimpleName()
								+ " bytes of another connection)");
			}
		}
	}

}
