/*-
 * #%L
 * HTTP Server
 * %%
 * Copyright (C) 2005 - 2026 Daniel Sagenschneider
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

package net.officefloor.server.stream;

import java.util.logging.Level;
import java.util.logging.Logger;
import java.nio.channels.FileChannel;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;

/**
 * Utility functionality for a {@link StreamBuffer}.
 * 
 * @author Daniel Sagenschneider
 */
public class StreamBufferUtil {

	/**
	 * {@link Logger}.
	 */
	private static final Logger LOGGER = Logger.getLogger(StreamBufferUtil.class.getName());

	/**
	 * Writes the chain of {@link StreamBuffer} content to the {@link OutputStream}.
	 * 
	 * @param headBuffer   Head {@link StreamBuffer}.
	 * @param outputStream Target {@link OutputStream}.
	 * @param bufferPool   {@link StreamBufferPool}.
	 * @throws IOException If fails to write.
	 */
	public static void write(StreamBuffer<ByteBuffer> headBuffer, OutputStream outputStream,
			StreamBufferPool<ByteBuffer> bufferPool) throws IOException {

		// Write the stream of content
		StreamBuffer<ByteBuffer> stream = headBuffer;
		while (stream != null) {
			if (stream.pooledBuffer != null) {
				// Write the pooled byte buffer
				BufferJvmFix.flip(stream.pooledBuffer);
				write(stream.pooledBuffer, outputStream);

			} else if (stream.unpooledByteBuffer != null) {
				// Write the unpooled byte buffer
				write(stream.unpooledByteBuffer, outputStream);

			} else {
				// Write the file content
				StreamBuffer<ByteBuffer> streamBuffer = bufferPool.getPooledStreamBuffer();
				boolean isWritten = false;
				try {
					ByteBuffer buffer = streamBuffer.pooledBuffer;
					long position = stream.fileBuffer.position;
					long count = stream.fileBuffer.count;
					int bytesRead;
					do {
						BufferJvmFix.clear(buffer);

						// Read bytes
						bytesRead = stream.fileBuffer.file.read(buffer, position);
						position += bytesRead;

						// Setup for bytes
						BufferJvmFix.flip(buffer);
						if (count >= 0) {
							count -= bytesRead;

							// Determine read further than necessary
							if (count < 0) {
								BufferJvmFix.limit(buffer, BufferJvmFix.limit(buffer) - (int) Math.abs(count));
								bytesRead = 0;
							}
						}

						// Write the buffer
						write(buffer, outputStream);
					} while (bytesRead > 0);

					// As here, written file
					isWritten = true;

				} finally {
					streamBuffer.release();

					// Close the file
					if (stream.fileBuffer.callback != null) {
						stream.fileBuffer.callback.complete(stream.fileBuffer.file, isWritten);
					}
				}
			}
			stream = stream.next;
		}
	}

	/**
	 * <p>
	 * Releases the chain of {@link StreamBuffer} instances that will not be
	 * written.
	 * <p>
	 * The {@link FileCompleteCallback} of each file is notified the file was not
	 * written. Typically, this is for the {@link FileChannel} to be closed.
	 * 
	 * @param <B>        Type of buffer.
	 * @param headBuffer Head {@link StreamBuffer}. May be <code>null</code>.
	 */
	public static <B> void releaseUnwritten(StreamBuffer<B> headBuffer) {
		while (headBuffer != null) {
			StreamBuffer<B> release = headBuffer;
			headBuffer = headBuffer.next;

			// Notify the file is not written
			if ((release.fileBuffer != null) && (release.fileBuffer.callback != null)) {
				try {
					release.fileBuffer.callback.complete(release.fileBuffer.file, false);
				} catch (Throwable ex) {
					// Must release the remaining buffers
					LOGGER.log(Level.WARNING, "Failure on completion of file not written", ex);
				}
			}

			// Release after (so next not cleared)
			release.release();
		}
	}

	/**
	 * Thread-local byte array reused across writes to avoid heap allocation on
	 * each call. Grows to the largest chunk seen on that thread.
	 */
	private static final ThreadLocal<byte[]> WRITE_BUFFER = ThreadLocal.withInitial(() -> new byte[8192]);

	/**
	 * Writes the {@link ByteBuffer} to the {@link OutputStream}.
	 *
	 * @param buffer       {@link ByteBuffer}.
	 * @param outputStream {@link OutputStream}.
	 * @throws IOException If fails to write {@link ByteBuffer} content to the
	 *                     {@link OutputStream}.
	 */
	private static final void write(ByteBuffer buffer, OutputStream outputStream) throws IOException {
		int length = BufferJvmFix.limit(buffer) - BufferJvmFix.position(buffer);
		if (length > 0) {
			byte[] bytes = WRITE_BUFFER.get();
			if (bytes.length < length) {
				bytes = new byte[length];
				WRITE_BUFFER.set(bytes);
			}
			buffer.get(bytes, 0, length);
			outputStream.write(bytes, 0, length);
		}
	};

	/**
	 * All access via static methods.
	 */
	private StreamBufferUtil() {
	}

}
