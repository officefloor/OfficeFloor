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

package net.officefloor.server.stream.impl;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.function.Consumer;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import net.officefloor.frame.test.MockTestSupport;
import net.officefloor.frame.test.TestSupportExtension;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.server.http.mock.MockStreamBufferPool;
import net.officefloor.server.http.stream.TemporaryFiles;
import net.officefloor.server.stream.BufferJvmFix;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBuffer.FileBuffer;

/**
 * Tests the {@link BufferPoolServerOutputStream}.
 * 
 * @author Daniel Sagenschneider
 */
@ExtendWith(TestSupportExtension.class)
public class BufferPoolServerOutputStreamTest {

	/**
	 * {@link MockTestSupport}.
	 */
	private final MockTestSupport mocks = new MockTestSupport();

	/**
	 * {@link MockStreamBufferPool}.
	 */
	private final MockStreamBufferPool bufferPool = new MockStreamBufferPool(() -> ByteBuffer.allocate(4));

	/**
	 * {@link BufferPoolServerOutputStream} to test.
	 */
	private final BufferPoolServerOutputStream<ByteBuffer> outputStream = new BufferPoolServerOutputStream<>(
			this.bufferPool);

	/**
	 * Ensure can write a single byte.
	 */
	@Test
	public void singleByte() throws IOException {
		this.outputStream.write(1);
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1));
	}

	/**
	 * Ensure can write no bytes.
	 */
	@Test
	public void noBytes() throws IOException {
		this.outputStream.write(new byte[] {});
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer));
	}

	/**
	 * Ensure can fill {@link StreamBuffer} without requiring a further
	 * {@link StreamBuffer}.
	 */
	@Test
	public void fillBuffer() throws IOException {
		this.outputStream.write(new byte[] { 1, 2, 3, 4 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3, 4));
	}

	/**
	 * Ensure can add further {@link StreamBuffer} instances as outputting.
	 */
	@Test
	public void multipleBuffers() throws IOException {
		this.outputStream.write(new byte[] { 1, 2, 3, 4, 5, 6 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3, 4),
				(buffer) -> assertPooledBuffer(buffer, 5, 6));
	}

	/**
	 * Ensure can interlace {@link ByteBuffer} into the output stream.
	 */
	@Test
	public void interlaceByteBuffer() throws IOException {
		this.outputStream.write(new byte[] { 1, 2, 3, 4 });
		this.outputStream.write(ByteBuffer.wrap(new byte[] { 5, 6, 7, 8, 9, 10 }).duplicate());
		this.outputStream.write(new byte[] { 11, 12, 13, 14 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3, 4),
				(buffer) -> assertUnpooledBuffer(buffer, 5, 6, 7, 8, 9, 10),
				(buffer) -> assertPooledBuffer(buffer, 11, 12, 13, 14));
	}

	/**
	 * <p>
	 * Ensure the {@link ByteBuffer} provided is not changed by the server sending
	 * its content.
	 * <p>
	 * The {@link ByteBuffer} is typically cached content that is written for many
	 * responses. The server sending the content moves the position of the
	 * {@link ByteBuffer} it is sending. This must not be the position of the
	 * {@link ByteBuffer} provided. Otherwise, the content is only sent for the
	 * first response.
	 */
	@Test
	public void byteBufferNotChangedBySending() throws IOException {

		// Cached content written for each response
		final ByteBuffer cachedContent = ByteBuffer.wrap(new byte[] { 1, 2, 3, 4, 5, 6 });

		// Write the cached content for multiple responses
		for (int response = 0; response < 3; response++) {
			this.outputStream.clear();
			this.outputStream.write(cachedContent);

			// Server sends the content
			StreamBuffer<ByteBuffer> buffer = this.outputStream.getBuffers();
			ByteBuffer sendBuffer = buffer.unpooledByteBuffer;
			byte[] sent = new byte[sendBuffer.remaining()];
			sendBuffer.get(sent);
			assertArrayEquals(new byte[] { 1, 2, 3, 4, 5, 6 }, sent, "Incorrect content for response " + response);

			// Cached content should not be changed
			assertEquals(0, cachedContent.position(), "Should not change position (response " + response + ")");
			assertEquals(6, cachedContent.remaining(), "Should not change remaining (response " + response + ")");
		}
		this.outputStream.clear();
	}

	/**
	 * Ensure can interlace {@link ByteBuffer} into the output stream, when data
	 * does not line up to end of {@link StreamBuffer}.
	 */
	@Test
	public void interlaceByteBufferNotOnBufferBoundary() throws IOException {
		this.outputStream.write(new byte[] { 1, 2 });
		this.outputStream.write(new byte[] { 3 });
		this.outputStream.write(ByteBuffer.wrap(new byte[] { 4 }).duplicate());
		this.outputStream.write(new byte[] { 5, 6, 7, 8, 9 });
		this.outputStream.write(ByteBuffer.wrap(new byte[] { 10 }).duplicate());
		this.outputStream.write(ByteBuffer.wrap(new byte[] { 11 }).duplicate());
		this.outputStream.write(new byte[] { 12 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3), (buffer) -> assertUnpooledBuffer(buffer, 4),
				(buffer) -> assertPooledBuffer(buffer, 5, 6, 7, 8), (buffer) -> assertPooledBuffer(buffer, 9),
				(buffer) -> assertUnpooledBuffer(buffer, 10), (buffer) -> assertUnpooledBuffer(buffer, 11),
				(buffer) -> assertPooledBuffer(buffer, 12));
	}

	/**
	 * Ensure can interlace {@link FileBuffer} into the output stream.
	 */
	@Test
	public void interlaceFileBuffer() throws IOException {
		this.outputStream.write(new byte[] { 1, 2, 3, 4 });
		this.outputStream.write(
				TemporaryFiles.getDefault().createTempFile("testInterlaceFileBuffer", new byte[] { 5, 6, 7, 8, 9, 10 }),
				null);
		this.outputStream.write(new byte[] { 11, 12, 13, 14 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3, 4),
				(buffer) -> assertFileBuffer(buffer, 5, 6, 7, 8, 9, 10),
				(buffer) -> assertPooledBuffer(buffer, 11, 12, 13, 14));
	}

	/**
	 * Ensure can interlace {@link FileBuffer} into the output stream, when data
	 * does not line up to end of {@link StreamBuffer}.
	 */
	@Test
	public void interlaceFileBufferNotOnBufferBoundary() throws IOException {
		this.outputStream.write(new byte[] { 1, 2 });
		this.outputStream.write(new byte[] { 3 });
		this.outputStream.write(TemporaryFiles.getDefault().createTempFile("testInterlaceFileBufferNotOnBufferBoundary",
				new byte[] { 4 }), null);
		this.outputStream.write(new byte[] { 5, 6, 7, 8, 9 });
		this.outputStream.write(TemporaryFiles.getDefault().createTempFile("testInterlaceFileBufferNotOnBufferBoundary",
				new byte[] { 10 }), null);
		this.outputStream.write(TemporaryFiles.getDefault().createTempFile("testInterlaceFileBufferNotOnBufferBoundary",
				new byte[] { 11 }), null);
		this.outputStream.write(new byte[] { 12 });
		this.assertBuffers((buffer) -> assertPooledBuffer(buffer, 1, 2, 3), (buffer) -> assertFileBuffer(buffer, 4),
				(buffer) -> assertPooledBuffer(buffer, 5, 6, 7, 8), (buffer) -> assertPooledBuffer(buffer, 9),
				(buffer) -> assertFileBuffer(buffer, 10), (buffer) -> assertFileBuffer(buffer, 11),
				(buffer) -> assertPooledBuffer(buffer, 12));
	}

	/**
	 * Ensure can clear the {@link BufferPoolServerOutputStream}.
	 */
	@Test
	public void clear() throws IOException {

		FileChannel stayOpenFile = TemporaryFiles.getDefault().createTempFile("testClear_leaveOpen", new byte[] { 9 });
		FileChannel closeFile = TemporaryFiles.getDefault().createTempFile("testClear_close", new byte[] { 10 });

		// Write content
		this.outputStream.write(new byte[] { 1, 2, 3, 4, 5 });
		this.outputStream.write(ByteBuffer.wrap(new byte[] { 6, 7, 8 }));
		this.outputStream.write(stayOpenFile, null);
		this.outputStream.write(closeFile, (file, isWritten) -> file.close());
		this.outputStream.write(11);
		assertEquals(11, this.outputStream.getContentLength(), "Incorrect content length");

		// Clear the output
		this.outputStream.clear();

		// Ensure the files are open/closed appropriately
		assertTrue(stayOpenFile.isOpen(), "File should still be open");
		assertFalse(closeFile.isOpen(), "File should be closed on clear");

		// Ensure all buffers released
		this.bufferPool.assertAllBuffersReturned();
		assertEquals(0, this.outputStream.getContentLength(), "Should be no content");

		// Ensure can write some further content
		this.outputStream.write(12);
		assertEquals(1, this.outputStream.getContentLength(), "Should start length incrementing again");

		// Ensure only data after the clear
		MockStreamBufferPool.releaseStreamBuffers(this.outputStream.getBuffers());
		InputStream input = MockStreamBufferPool.createInputStream(this.outputStream.getBuffers());
		assertEquals(12, input.read(), "Incorrect value after clear");
		assertEquals(-1, input.read(), "Should be only the byte");
	}

	/**
	 * Ensure triggers close.
	 */
	@Test
	public void close() throws IOException {

		final CloseHandler handler = this.mocks.createMock(CloseHandler.class);
		final BufferPoolServerOutputStream<ByteBuffer> outputStream = new BufferPoolServerOutputStream<>(
				this.bufferPool, handler);

		// Record close only once
		this.mocks.recordReturn(handler, handler.isClosed(), false);
		handler.close();
		this.mocks.recordReturn(handler, handler.isClosed(), true);

		// Replay
		this.mocks.replayMockObjects();

		// Close
		outputStream.close();

		// Should only close once
		outputStream.close();

		// Verify close only once
		this.mocks.verifyMockObjects();
	}

	/**
	 * Closed operation {@link Function} interface.
	 */
	private static interface ClosedOperation {
		void run() throws IOException;
	}

	/**
	 * Ensure {@link IOException} itestf closed.
	 */
	@Test
	public void ensureClosed() throws IOException {

		// Close the output
		this.outputStream.close();

		// Tests that exception on being closed
		Consumer<ClosedOperation> test = (operation) -> {
			try {
				operation.run();
				fail("Should not be successful");
			} catch (IOException ex) {
				assertEquals("Closed", ex.getMessage(), "Incorrect cause");
			}
		};

		// Ensure closed
		test.accept(() -> this.outputStream.flush());
		test.accept(() -> this.outputStream.getServerWriter(ServerHttpConnection.DEFAULT_HTTP_ENTITY_CHARSET));
		test.accept(() -> this.outputStream.write(new byte[] { 1 }));
		test.accept(() -> this.outputStream.write(ByteBuffer.wrap(new byte[] { 2 })));
		test.accept(() -> this.outputStream
				.write(TemporaryFiles.getDefault().createTempFile("testEnsureClosed", "not written"), null));
		test.accept(() -> this.outputStream.write(3));
		test.accept(() -> this.outputStream.write(new byte[] { 4 }, 0, 1));
	}

	/**
	 * Validates the {@link StreamBuffer} instances from the
	 * {@link BufferPoolServerOutputStream}.
	 * 
	 * @param validators Listing of validators for each {@link StreamBuffer}.
	 */
	@SafeVarargs
	private final void assertBuffers(Function<StreamBuffer<ByteBuffer>, Integer>... validators) {
		StreamBuffer<ByteBuffer> buffer = this.outputStream.getBuffers();
		int expectedTotalBytes = 0;
		for (Function<StreamBuffer<ByteBuffer>, Integer> validator : validators) {
			expectedTotalBytes += validator.apply(buffer);
			buffer = buffer.next;
		}
		assertNull(buffer, "Incorrect number of buffers"); // move past end
		assertEquals(expectedTotalBytes, this.outputStream.getContentLength(), "Incorrect Content-Length");
	}

	/**
	 * Asserts the {@link StreamBuffer} content.
	 * 
	 * @param buffer        {@link StreamBuffer}.
	 * @param expectedBytes Expected bytes.
	 * @return Number of bytes in buffer.
	 */
	private static int assertPooledBuffer(StreamBuffer<ByteBuffer> buffer, int... expectedBytes) {
		assertNotNull(buffer.pooledBuffer, "Should be pooled buffer");
		ByteBuffer data = buffer.pooledBuffer;
		assertTrue(BufferJvmFix.position(data) >= expectedBytes.length, "Buffer should be larger than expected bytes");
		for (int i = 0; i < expectedBytes.length; i++) {
			assertEquals(expectedBytes[i], data.get(i), "Incorrect byte " + i);
		}
		for (int i = expectedBytes.length; i < BufferJvmFix.position(data); i++) {
			assertEquals(0, data.get(i), "Rest of buffer empty for byte " + i);
		}
		return expectedBytes.length;
	}

	/**
	 * Asserts the {@link StreamBuffer} content.
	 * 
	 * @param buffer        {@link StreamBuffer}.
	 * @param expectedBytes Expected bytes.
	 * @return Number of bytes in buffer.
	 */
	private static int assertUnpooledBuffer(StreamBuffer<ByteBuffer> buffer, int... expectedBytes) {
		assertNotNull(buffer.unpooledByteBuffer, "Should be unpooled buffer");
		ByteBuffer byteBuffer = buffer.unpooledByteBuffer;
		assertEquals(expectedBytes.length, byteBuffer.remaining(), "Incorrect number of bytes");
		for (int i = 0; i < expectedBytes.length; i++) {
			assertEquals(expectedBytes[i], byteBuffer.get(), "Incorrect byte " + i);
		}
		return expectedBytes.length;
	}

	/**
	 * Asserts the {@link StreamBuffer} content.
	 * 
	 * @param buffer        {@link StreamBuffer}.
	 * @param expectedBytes Expected bytes.
	 * @return Number of bytes in buffer.
	 */
	private static int assertFileBuffer(StreamBuffer<ByteBuffer> buffer, int... expectedBytes) {
		try {
			assertNotNull(buffer.fileBuffer, "Should be file buffer");
			FileBuffer fileBuffer = buffer.fileBuffer;
			long count = (fileBuffer.count < 0) ? fileBuffer.file.size() : fileBuffer.count;
			assertEquals(expectedBytes.length, count, "Incorrect number of bytes");
			ByteBuffer input = ByteBuffer.allocate(1);
			for (int i = 0; i < expectedBytes.length; i++) {
				BufferJvmFix.clear(input);
				assertEquals(1, fileBuffer.file.read(input), "Failed to read byte " + i);
				assertEquals(expectedBytes[i], input.get(0), "Incorrect byte " + i);
			}
			return expectedBytes.length;
		} catch (IOException ex) {
			return fail(ex);
		}
	}

}
