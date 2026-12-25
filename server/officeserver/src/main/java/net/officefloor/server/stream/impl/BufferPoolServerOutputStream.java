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

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.CharBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CoderResult;
import java.nio.charset.CodingErrorAction;

import net.officefloor.server.stream.FileCompleteCallback;
import net.officefloor.server.stream.ServerOutputStream;
import net.officefloor.server.stream.ServerWriter;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferPool;

/**
 * {@link ServerOutputStream} that writes to {@link StreamBuffer} instances from
 * a {@link StreamBufferPool}.
 * 
 * @author Daniel Sagenschneider
 */
public class BufferPoolServerOutputStream<B> extends ServerOutputStream {

	/**
	 * {@link StreamBufferPool}.
	 */
	private final StreamBufferPool<B> bufferPool;

	/**
	 * {@link CloseHandler}.
	 */
	private final CloseHandler closeHandler;

	/**
	 * Head {@link StreamBuffer}.
	 */
	private StreamBuffer<B> head = null;

	/**
	 * Tail {@link StreamBuffer}.
	 */
	private StreamBuffer<B> tail = null;

	/**
	 * <code>Content-Length</code>.
	 */
	private long contentLength = 0;

	/**
	 * Instantiate.
	 * 
	 * @param bufferPool   {@link StreamBufferPool}.
	 * @param closeHandler {@link CloseHandler}.
	 */
	public BufferPoolServerOutputStream(StreamBufferPool<B> bufferPool, CloseHandler closeHandler) {
		this.bufferPool = bufferPool;
		this.closeHandler = closeHandler;
	}

	/**
	 * Instantiate.
	 * 
	 * @param bufferPool {@link StreamBufferPool}.
	 */
	public BufferPoolServerOutputStream(StreamBufferPool<B> bufferPool) {
		this(bufferPool, new CloseHandler() {

			private boolean isClosed = false;

			@Override
			public boolean isClosed() {
				return this.isClosed;
			}

			@Override
			public void close() {
				this.isClosed = true;
			}
		});
	}

	/**
	 * Obtains the {@link ServerWriter}.
	 * 
	 * @param charset {@link Charset} for writing out {@link String} data.
	 * @return {@link ServerWriter}.
	 * @throws IOException Should {@link ServerOutputStream} be closed.
	 */
	public ServerWriter getServerWriter(Charset charset) throws IOException {
		this.ensureOpen();
		return new BufferPoolServerWriter(charset);
	}

	/**
	 * Obtains the content length of output data.
	 * 
	 * @return Content length of output data.
	 */
	public long getContentLength() {
		return this.contentLength;
	}

	/**
	 * Obtains the head {@link StreamBuffer} instances used by this
	 * {@link ServerOutputStream}.
	 * 
	 * @return {@link StreamBuffer} instances used by this
	 *         {@link ServerOutputStream}.
	 */
	public StreamBuffer<B> getBuffers() {
		return this.head;
	}

	/**
	 * Clears this {@link OutputStream} and releases the {@link StreamBuffer}
	 * instances.
	 * 
	 * @throws IOException If failure in clearing {@link OutputStream}.
	 */
	public void clear() throws IOException {

		// Release all the buffers (and clear list)
		while (this.head != null) {
			StreamBuffer<B> release = this.head;
			this.head = this.head.next;

			// Determine if file with callback
			if ((release.fileBuffer != null) && (release.fileBuffer.callback != null)) {
				// File will not be written, so complete
				release.fileBuffer.callback.complete(release.fileBuffer.file, false);
			}

			// Release after (so next not cleared)
			release.release();
		}
		this.tail = null;

		// No content
		this.contentLength = 0;
	}

	/**
	 * Ensures the {@link OutputStream} is open.
	 * 
	 * @throws IOException If {@link OutputStream} is closed.
	 */
	private final void ensureOpen() throws IOException {
		if (this.closeHandler.isClosed()) {
			throw new IOException("Closed");
		}
	}

	/*
	 * ===================== ServerOutputStream ======================
	 */

	@Override
	public void write(ByteBuffer buffer) throws IOException {
		this.ensureOpen();

		// Capture bytes being added
		// (implementation may copy out bytes to stream buffer)
		int bytesToInclude = buffer.remaining();

		// Add the unpooled buffer
		// (duplicate, as sending moves the position and the buffer provided is
		// typically cached content that is written for many responses)
		StreamBuffer<B> streamBuffer = this.bufferPool.getUnpooledStreamBuffer(buffer.duplicate());
		if (this.head == null) {
			// First buffer
			this.head = streamBuffer;
			this.tail = streamBuffer;
		} else {
			// Append buffer
			this.tail.next = streamBuffer;
			this.tail = streamBuffer;
		}

		// Content included
		this.contentLength += bytesToInclude;
	}

	@Override
	public void write(FileChannel file, long position, long count, FileCompleteCallback callback) throws IOException {
		this.ensureOpen();

		// Add the file buffer
		StreamBuffer<B> fileBuffer = this.bufferPool.getFileStreamBuffer(file, position, count, callback);
		if (this.head == null) {
			this.head = fileBuffer;
			this.tail = fileBuffer;
		} else {
			// Add buffer
			this.tail.next = fileBuffer;
			this.tail = fileBuffer;
		}

		// Content included
		count = (count < 0) ? file.size() - position : count;
		this.contentLength += count;
	}

	@Override
	public void write(FileChannel file, FileCompleteCallback callback) throws IOException {
		this.write(file, 0, -1, callback);
	}

	@Override
	public void write(int b) throws IOException {
		this.ensureOpen();

		// Ensure have current pooled buffer
		if (this.tail == null) {
			// Add first buffer
			StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
			this.head = streamBuffer;
			this.tail = streamBuffer;
		} else if (this.tail.pooledBuffer == null) {
			// Last is not pooled, so add pooled
			StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
			this.tail.next = streamBuffer;
			this.tail = streamBuffer;
		}

		// Write the byte to the current buffer
		boolean isWritten = this.tail.write((byte) b);

		// Determine if full and must write to another buffer
		if (!isWritten) {
			// Add another buffer and write the data
			StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
			this.tail.next = streamBuffer;
			this.tail = streamBuffer;
			isWritten = this.tail.write((byte) b);
			if (!isWritten) {
				// Should always be able to write a byte to a new buffer
				throw new IOException(
						"Failed to write byte " + String.valueOf(b) + " to new " + this.tail.getClass().getName());
			}
		}

		// Additional byte written
		this.contentLength++;
	}

	@Override
	public void write(byte[] bytes, int off, int len) throws IOException {
		this.ensureOpen();

		// All mutation of values
		int offset = off;
		int remaining = len;

		// Ensure have current pooled buffer
		if (this.tail == null) {
			// Add first buffer
			StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
			this.head = streamBuffer;
			this.tail = streamBuffer;
		} else if (this.tail.pooledBuffer == null) {
			// Last is not pooled, so add pooled
			StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
			this.tail.next = streamBuffer;
			this.tail = streamBuffer;
		}

		// Keep writing to buffers until complete
		do {

			// Write the bytes to buffer
			int bytesWritten = this.tail.write(bytes, offset, remaining);

			// Determine number of bytes remaining
			remaining -= bytesWritten;

			// Adjust for potential another write
			if (remaining > 0) {
				offset += bytesWritten;
				StreamBuffer<B> streamBuffer = this.bufferPool.getPooledStreamBuffer();
				this.tail.next = streamBuffer;
				this.tail = streamBuffer;
			}

		} while (remaining > 0);

		// Content written
		this.contentLength += len;
	}

	@Override
	public void flush() throws IOException {
		this.ensureOpen();

		// Nothing to flush, as always writes straight to buffers
	}

	@Override
	public void close() throws IOException {

		// Ensure close only once
		if (this.closeHandler.isClosed()) {
			return; // already closed
		}

		// Handle close
		this.closeHandler.close();
	}

	/**
	 * Size of the scratch buffers for encoding text.
	 */
	private static final int SCRATCH_SIZE = 1024;

	/**
	 * Scratch buffers for encoding text. They are only used within a write (never
	 * holding content between writes), so are shared by all {@link ServerWriter}
	 * instances used by the {@link Thread}.
	 */
	private static final ThreadLocal<Scratch> SCRATCH = new ThreadLocal<Scratch>() {
		@Override
		protected Scratch initialValue() {
			return new Scratch();
		}
	};

	/**
	 * Scratch buffers for encoding text.
	 */
	private static class Scratch {

		/**
		 * Characters to encode.
		 */
		private final CharBuffer chars = CharBuffer.allocate(SCRATCH_SIZE);

		/**
		 * Encoded bytes.
		 */
		private final ByteBuffer bytes = ByteBuffer.allocate(SCRATCH_SIZE * 4);
	}

	/**
	 * <p>
	 * {@link StreamBufferPool} {@link ServerWriter}.
	 * <p>
	 * This encodes the text straight to the {@link StreamBuffer} instances. It
	 * holds no text between writes (except the first half of a surrogate pair
	 * split across writes). Therefore, content is in the order written, whether
	 * written by this {@link ServerWriter}, another {@link ServerWriter} or
	 * directly to the {@link ServerOutputStream}. It also avoids the buffer the
	 * JDK {@link java.io.OutputStreamWriter} allocates for each instance (as a
	 * {@link ServerWriter} is created for each text response).
	 */
	private class BufferPoolServerWriter extends ServerWriter {

		/**
		 * {@link CharsetEncoder}. As per the JDK {@link java.io.OutputStreamWriter},
		 * text that can not be encoded is replaced.
		 */
		private final CharsetEncoder encoder;

		/**
		 * High surrogate awaiting its low surrogate in the next write. Zero if none.
		 */
		private char highSurrogate = 0;

		/**
		 * Indicates if this {@link ServerWriter} is closed.
		 */
		private boolean isWriterClosed = false;

		/**
		 * Instantiate.
		 * 
		 * @param charset {@link Charset}.
		 */
		private BufferPoolServerWriter(Charset charset) {
			this.encoder = charset.newEncoder().onMalformedInput(CodingErrorAction.REPLACE)
					.onUnmappableCharacter(CodingErrorAction.REPLACE);
		}

		/**
		 * Ensures this {@link ServerWriter} is open.
		 * 
		 * @throws IOException If closed.
		 */
		private void ensureWriterOpen() throws IOException {
			if (this.isWriterClosed || BufferPoolServerOutputStream.this.closeHandler.isClosed()) {
				throw new IOException("Stream closed");
			}
		}

		/**
		 * Encodes the characters of the scratch to the {@link StreamBuffer}
		 * instances.
		 * 
		 * @param scratch      {@link Scratch} with characters to encode (in write
		 *                     mode).
		 * @param isEndOfInput Indicates if end of the text.
		 * @throws IOException If fails to write the encoded text.
		 */
		private void encode(Scratch scratch, boolean isEndOfInput) throws IOException {
			CharBuffer chars = scratch.chars;
			ByteBuffer bytes = scratch.bytes;
			chars.flip();
			for (;;) {
				bytes.clear();
				CoderResult result = this.encoder.encode(chars, bytes, isEndOfInput);
				if (bytes.position() > 0) {
					BufferPoolServerOutputStream.this.write(bytes.array(), 0, bytes.position());
				}
				if (result.isUnderflow()) {
					break; // all characters encoded (that can be without further input)
				}
				if (!result.isOverflow()) {
					result.throwException(); // (not expected, as replaces)
				}
			}

			// Only a high surrogate awaiting its low surrogate is not encoded
			this.highSurrogate = chars.hasRemaining() ? chars.get() : 0;
			chars.clear();
		}

		/**
		 * Obtains the {@link Scratch} ready to load characters.
		 * 
		 * @return {@link Scratch}.
		 */
		private Scratch getScratch() {
			Scratch scratch = SCRATCH.get();
			scratch.chars.clear();
			if (this.highSurrogate != 0) {
				// Include the high surrogate from the previous write
				scratch.chars.put(this.highSurrogate);
				this.highSurrogate = 0;
			}
			return scratch;
		}

		/*
		 * ============= ServerWriter =====================
		 */

		@Override
		public void write(byte[] encodedBytes) throws IOException {
			this.ensureWriterOpen();
			BufferPoolServerOutputStream.this.write(encodedBytes);
		}

		@Override
		public void write(ByteBuffer encodedBytes) throws IOException {
			this.ensureWriterOpen();
			BufferPoolServerOutputStream.this.write(encodedBytes);
		}

		@Override
		public void write(FileChannel file, long position, long count, FileCompleteCallback callback)
				throws IOException {
			this.ensureWriterOpen();
			BufferPoolServerOutputStream.this.write(file, position, count, callback);
		}

		@Override
		public void write(FileChannel file, FileCompleteCallback callback) throws IOException {
			this.ensureWriterOpen();
			BufferPoolServerOutputStream.this.write(file, callback);
		}

		/*
		 * ================= Writer =======================
		 */

		@Override
		public void write(int c) throws IOException {
			this.ensureWriterOpen();
			Scratch scratch = this.getScratch();
			scratch.chars.put((char) c);
			this.encode(scratch, false);
		}

		@Override
		public void write(char[] cbuf) throws IOException {
			this.write(cbuf, 0, cbuf.length);
		}

		@Override
		public void write(char[] cbuf, int off, int len) throws IOException {
			this.ensureWriterOpen();
			if ((off < 0) || (len < 0) || (off > cbuf.length - len)) {
				throw new IndexOutOfBoundsException();
			}
			int end = off + len;
			while (off < end) {
				Scratch scratch = this.getScratch();
				int length = Math.min(end - off, scratch.chars.remaining());
				scratch.chars.put(cbuf, off, length);
				off += length;
				this.encode(scratch, false);
			}
		}

		@Override
		public void write(String str) throws IOException {
			this.write(str, 0, str.length());
		}

		@Override
		public void write(String str, int off, int len) throws IOException {
			this.ensureWriterOpen();
			if ((off < 0) || (len < 0) || (off > str.length() - len)) {
				throw new IndexOutOfBoundsException();
			}
			int end = off + len;
			while (off < end) {
				Scratch scratch = this.getScratch();
				int position = scratch.chars.position();
				int length = Math.min(end - off, scratch.chars.remaining());
				str.getChars(off, off + length, scratch.chars.array(), position);
				scratch.chars.position(position + length);
				off += length;
				this.encode(scratch, false);
			}
		}

		@Override
		public Writer append(CharSequence csq) throws IOException {
			CharSequence text = (csq == null) ? "null" : csq;
			return this.append(text, 0, text.length());
		}

		@Override
		public Writer append(CharSequence csq, int start, int end) throws IOException {
			this.ensureWriterOpen();
			CharSequence text = (csq == null) ? "null" : csq;
			if ((start < 0) || (start > end) || (end > text.length())) {
				throw new IndexOutOfBoundsException();
			}
			if (text instanceof String) {
				this.write((String) text, start, end - start);
				return this;
			}
			while (start < end) {
				Scratch scratch = this.getScratch();
				while ((start < end) && (scratch.chars.hasRemaining())) {
					scratch.chars.put(text.charAt(start++));
				}
				this.encode(scratch, false);
			}
			return this;
		}

		@Override
		public Writer append(char c) throws IOException {
			this.write(c);
			return this;
		}

		@Override
		public void flush() throws IOException {
			this.ensureWriterOpen();

			// Nothing to flush, as always writes straight to buffers
		}

		@Override
		public void close() throws IOException {

			// Determine if already closed
			if (BufferPoolServerOutputStream.this.closeHandler.isClosed() || this.isWriterClosed) {
				return; // already closed
			}

			// Complete the text (high surrogate without low surrogate is replaced)
			Scratch scratch = this.getScratch();
			this.encode(scratch, true);
			ByteBuffer bytes = scratch.bytes;
			bytes.clear();
			this.encoder.flush(bytes);
			if (bytes.position() > 0) {
				BufferPoolServerOutputStream.this.write(bytes.array(), 0, bytes.position());
			}

			// Close (flagging closed after, as closing may flush this writer)
			try {
				BufferPoolServerOutputStream.this.close();
			} finally {
				this.isWriterClosed = true;
			}
		}
	}

}
