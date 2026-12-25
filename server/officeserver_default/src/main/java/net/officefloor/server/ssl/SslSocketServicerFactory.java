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

package net.officefloor.server.ssl;

import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLEngineResult.HandshakeStatus;
import javax.net.ssl.SSLEngineResult.Status;
import javax.net.ssl.SSLSession;

import net.officefloor.frame.api.manage.ProcessManager;
import net.officefloor.frame.api.team.ThreadLocalAwareTeam;
import net.officefloor.server.RequestHandler;
import net.officefloor.server.RequestServicer;
import net.officefloor.server.RequestServicerFactory;
import net.officefloor.server.ResponseHeaderWriter;
import net.officefloor.server.ResponseWriter;
import net.officefloor.server.SocketRunnable;
import net.officefloor.server.SocketServicer;
import net.officefloor.server.SocketServicerFactory;
import net.officefloor.server.stream.BufferJvmFix;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferUtil;
import net.officefloor.server.stream.StreamBuffer.FileBuffer;
import net.officefloor.server.stream.StreamBufferPool;

/**
 * SSL {@link SocketServicerFactory}.
 * 
 * @author Daniel Sagenschneider
 */
public class SslSocketServicerFactory<R> implements SocketServicerFactory<R>, RequestServicerFactory<R> {

	/**
	 * {@link Logger}.
	 */
	private static final Logger LOGGER = Logger.getLogger(SslSocketServicerFactory.class.getName());

	/**
	 * {@link SSLContext}.
	 */
	private final SSLContext sslContext;

	/**
	 * Delegate {@link SocketServicerFactory}.
	 */
	private final SocketServicerFactory<R> delegateSocketServicerFactory;

	/**
	 * Delegate {@link RequestServicerFactory}.
	 */
	private final RequestServicerFactory<R> delegateRequestServicerFactory;

	/**
	 * {@link Executor}.
	 */
	private final Executor executor;

	/**
	 * Instantiate.
	 * 
	 * @param sslContext                     {@link SSLContext}.
	 * @param delegateSocketServicerFactory  Delegate {@link SocketServicerFactory}.
	 * @param delegateRequestServicerFactory Delegate
	 *                                       {@link RequestServicerFactory}.
	 * @param executor                       {@link Executor}.
	 */
	public SslSocketServicerFactory(SSLContext sslContext, SocketServicerFactory<R> delegateSocketServicerFactory,
			RequestServicerFactory<R> delegateRequestServicerFactory, Executor executor) {
		this.sslContext = sslContext;
		this.delegateSocketServicerFactory = delegateSocketServicerFactory;
		this.delegateRequestServicerFactory = delegateRequestServicerFactory;
		this.executor = executor;
	}

	/**
	 * Maximum number of pooled buffers to copy a packet into. A packet requiring
	 * more (very small pooled buffers) is provided its own buffer.
	 */
	private static final int MAX_POOLED_BUFFERS_PER_PACKET = 4;

	/**
	 * Scratch {@link ByteBuffer} of the {@link Thread} to wrap a packet. It is only
	 * used within a wrap (the packet is copied out before the next wrap).
	 */
	private static final ThreadLocal<ByteBuffer> WRAP_SCRATCH_BUFFER = new ThreadLocal<>();

	/**
	 * Obtains the scratch {@link ByteBuffer} to wrap a packet.
	 * 
	 * @param packetBufferSize Size of the largest packet.
	 * @return Scratch {@link ByteBuffer} ready to wrap a packet.
	 */
	private static ByteBuffer getWrapScratchBuffer(int packetBufferSize) {
		ByteBuffer scratch = WRAP_SCRATCH_BUFFER.get();
		if ((scratch == null) || (scratch.capacity() < packetBufferSize)) {
			scratch = ByteBuffer.allocate(packetBufferSize);
			WRAP_SCRATCH_BUFFER.set(scratch);
		}
		BufferJvmFix.clear(scratch);
		return scratch;
	}

	/*
	 * ================ SocketServicerFactory ==========================
	 */

	@Override
	public SocketServicer<R> createSocketServicer(RequestHandler<R> requestHandler) {

		// Create the entity
		SSLEngine engine = this.sslContext.createSSLEngine();
		engine.setUseClientMode(false); // server mode

		// Create the delegate socket servicer
		SocketServicer<R> delegateSocketServicer = this.delegateSocketServicerFactory
				.createSocketServicer(requestHandler);

		// Create the delegate request servicer
		RequestServicer<R> delegateRequestServicer = this.delegateRequestServicerFactory
				.createRequestServicer(delegateSocketServicer);

		// Return the SSL socket servicer
		return new SslSocketServicer(engine, requestHandler, delegateSocketServicer, delegateRequestServicer);
	}

	/*
	 * =============== RequestServicerFactory ===========================
	 */

	@Override
	@SuppressWarnings("unchecked")
	public RequestServicer<R> createRequestServicer(SocketServicer<R> socketServicer) {
		return (RequestServicer<R>) socketServicer;
	}

	/**
	 * SSL {@link SocketServicer}.
	 */
	private class SslSocketServicer implements SocketRunnable, SocketServicer<R>, RequestServicer<R> {

		/**
		 * {@link SSLEngine}.
		 */
		private final SSLEngine engine;

		/**
		 * {@link RequestHandler}.
		 */
		private final RequestHandler<R> requestHandler;

		/**
		 * {@link StreamBufferPool}.
		 */
		private final StreamBufferPool<ByteBuffer> bufferPool;

		/**
		 * Delegate {@link SocketServicer}.
		 */
		private final SocketServicer<R> delegateSocketServicer;

		/**
		 * Delegate {@link RequestServicer}.
		 */
		private final RequestServicer<R> delegateRequestServicer;

		/**
		 * {@link ByteBuffer} instances containing the read data from the {@link Socket}
		 * to be unwrapped to the application.
		 */
		private final Deque<ByteBuffer> socketToUnwrapBuffers = new LinkedList<>();

		/**
		 * Limit of the current {@link Socket} data to unwrap {@link ByteBuffer}.
		 */
		private int currentSocketToUnwrapLimit = 0;

		/**
		 * <p>
		 * {@link StreamBuffer} instance containing the unwrap to application data.
		 * <p>
		 * The delegate {@link SocketServicer} (and its requests) continue to reference
		 * the data after being provided it. Therefore, this is not released on
		 * servicing the data. Further unwrapped data is appended until it is full. It
		 * is then retired to the {@link #previousRequestBuffers}.
		 * <p>
		 * The application data is always within the <code>pooledBuffer</code>. Should
		 * the {@link StreamBuffer} be unpooled, it is wrapped to appear pooled.
		 */
		private StreamBuffer<ByteBuffer> currentUnwrapToAppBuffer = null;

		/**
		 * Indicates if data of the {@link #currentUnwrapToAppBuffer} has been provided
		 * to the delegate {@link SocketServicer}.
		 */
		private boolean isUnwrapToAppBufferServiced = false;

		/**
		 * <p>
		 * Head {@link StreamBuffer} to linked list of retired unwrap to application
		 * {@link StreamBuffer} instances. These are released with the next request.
		 * <p>
		 * The next request is at or after every request with data in these
		 * {@link StreamBuffer} instances. Therefore, they are released once that
		 * request and all requests before it have responded.
		 */
		private StreamBuffer<ByteBuffer> previousRequestBuffers = null;

		/**
		 * {@link StreamBuffer} instance containing the application to wrap data.
		 */
		private StreamBuffer<ByteBuffer> currentAppToWrapBuffer = null;

		/**
		 * Active {@link SslRequest} instances in order.
		 */
		private final List<SslRequest> sslRequests = new LinkedList<>();

		/**
		 * Current {@link SslRunnable} being run.
		 */
		private SslRunnable sslRunnable = null;

		/**
		 * Failure in attempting to process.
		 */
		private IOException failure = null;

		/**
		 * Indicates if the connection has been terminated.
		 */
		private boolean isTerminated = false;

		/**
		 * <p>
		 * Indicates if the delegate {@link SocketServicer} is servicing data.
		 * <p>
		 * A request responding while being handled has its response written from
		 * within the delegate servicing the data. Writing the response processes the
		 * {@link SSLEngine}. This must not provide further data to the delegate, as the
		 * delegate is part way through the data it already has.
		 */
		private boolean isDelegateServicing = false;

		/**
		 * Instantiate.
		 * 
		 * @param engine                  {@link SSLEngine}.
		 * @param requestHandler          {@link RequestHandler}.
		 * @param delegateSocketServicer  Delegate {@link SocketServicer}.
		 * @param delegateRequestServicer Delegate {@link RequestServicer}.
		 */
		private SslSocketServicer(SSLEngine engine, RequestHandler<R> requestHandler,
				SocketServicer<R> delegateSocketServicer, RequestServicer<R> delegateRequestServicer) {
			this.engine = engine;
			this.requestHandler = requestHandler;
			this.delegateSocketServicer = delegateSocketServicer;
			this.delegateRequestServicer = delegateRequestServicer;

			// Obtain the buffer pool and server overload handler
			this.bufferPool = requestHandler.getStreamBufferPool();
		}

		/**
		 * Obtains a new {@link StreamBuffer} for the unwrap to application data.
		 */
		private void newUnwrapToAppBuffer() {
			this.currentUnwrapToAppBuffer = this.bufferPool.getPooledStreamBuffer();
			this.isUnwrapToAppBufferServiced = false;
		}

		/**
		 * Retires the current unwrap to application {@link StreamBuffer}, as no further
		 * data is to be added to it. It is released once the requests using its data
		 * have responded.
		 */
		private void retireUnwrapToAppBuffer() {
			StreamBuffer<ByteBuffer> retire = this.currentUnwrapToAppBuffer;
			this.currentUnwrapToAppBuffer = null;
			retire.next = this.previousRequestBuffers;
			this.previousRequestBuffers = retire;
		}

		/**
		 * Undertakes a safe operation.
		 * 
		 * @param safeOperation Safe operation.
		 */
		private void runSafe(Supplier<SslRunnable> safeOperation) {

			// Undertake safe operation
			SslRunnable runnable = null;
			synchronized (this) {
				runnable = safeOperation.get();
			}

			// Must initiate runnable outside locks due to blocking teams
			// (In particular ThreadLocalAwareTeam that will block keeping lock)
			if (runnable != null) {
				SslSocketServicerFactory.this.executor.execute(runnable);
			}
		}

		/**
		 * Undertakes a safe operation.
		 * 
		 * @param safeOperation Safe operation.
		 */
		private void runSafe(Runnable safeOperation) {
			synchronized (this) {
				safeOperation.run();
			}
		}

		/*
		 * ================= SocketServicer ====================
		 */

		@Override
		public void service(StreamBuffer<ByteBuffer> readBuffer, long bytesRead, boolean isNewBuffer) {
			this.runSafe(() -> {

				// Include the read data
				ByteBuffer buffer = readBuffer.pooledBuffer.duplicate();
				BufferJvmFix.flip(buffer);
				if (!isNewBuffer) {
					// Same buffer, so add just the new data
					BufferJvmFix.position(buffer, this.currentSocketToUnwrapLimit);
				}

				// Set the limit after the newly read data
				this.currentSocketToUnwrapLimit = BufferJvmFix.limit(buffer);

				// Add to the data to be processed
				this.socketToUnwrapBuffers.add(buffer);

				// Process (with handshake data written immediately)
				return this.process(null);
			});
		}

		@Override
		public void resume() {
			this.runSafe(() -> {

				// Nothing to resume if terminated (or failed)
				if (this.isTerminated || (this.failure != null)) {
					return null;
				}

				// Delegate first services the decrypted data it already has
				this.isDelegateServicing = true;
				try {
					this.delegateSocketServicer.resume();
				} catch (Throwable ex) {
					// Failure in servicing, so close connection
					this.requestHandler.closeConnection(ex);
					return null;
				} finally {
					this.isDelegateServicing = false;
				}

				// Continue decrypting the data held while reading was halted
				return this.process(null);
			});
		}

		@Override
		public void terminate() {
			this.runSafe(() -> {
				// No further processing (buffers kept for requests being serviced)
				this.isTerminated = true;
			});
		}

		@Override
		public void release() {
			this.runSafe(() -> {

				// No further processing
				this.isTerminated = true;

				// Release buffers
				if (this.currentUnwrapToAppBuffer != null) {
					this.currentUnwrapToAppBuffer.release();
					this.currentUnwrapToAppBuffer = null;
				}
				while (this.previousRequestBuffers != null) {
					StreamBuffer<ByteBuffer> release = this.previousRequestBuffers;
					this.previousRequestBuffers = this.previousRequestBuffers.next;
					release.release();
				}

				// Release the responses yet to be sent
				StreamBuffer<ByteBuffer> unsentHead = this.currentAppToWrapBuffer;
				this.currentAppToWrapBuffer = null;
				StreamBufferUtil.releaseUnwritten(unsentHead);

				// Release the SSL requests
				for (Iterator<SslRequest> iterator = this.sslRequests.iterator(); iterator.hasNext();) {
					SslRequest sslRequest = iterator.next();

					// Release the previous request buffers
					while (sslRequest.releaseRequestBuffers != null) {
						StreamBuffer<ByteBuffer> release = sslRequest.releaseRequestBuffers;
						sslRequest.releaseRequestBuffers = sslRequest.releaseRequestBuffers.next;
						release.release();
					}

					// Release the response buffers
					StreamBuffer<ByteBuffer> unwrittenHead = sslRequest.headResponseBuffer;
					sslRequest.headResponseBuffer = null;
					StreamBufferUtil.releaseUnwritten(unwrittenHead);

					// Release the prepare buffers
					unwrittenHead = sslRequest.prepareHeadBuffer;
					sslRequest.prepareHeadBuffer = null;
					StreamBufferUtil.releaseUnwritten(unwrittenHead);

					// Released so remove request
					iterator.remove();
				}
			});
		}

		/*
		 * ================== RequestServicer ===================
		 */

		@Override
		public ProcessManager service(R request, ResponseWriter responseWriter) {
			ProcessManager[] processManager = new ProcessManager[] { null };
			this.runSafe(() -> {

				// Create and register the SSL request
				final SslRequest sslRequest = new SslRequest(this.previousRequestBuffers, responseWriter);
				this.sslRequests.add(sslRequest);
				this.previousRequestBuffers = null; // included for release

				// Application level request, so delegate
				try {
					processManager[0] = this.delegateRequestServicer.service(request, new ResponseWriter() {

						@Override
						public StreamBufferPool<ByteBuffer> getStreamBufferPool() {
							return SslSocketServicer.this.bufferPool;
						}

						@Override
						public void execute(SocketRunnable runnable) {
							SslSocketServicer.this.requestHandler.execute(runnable);
						}

						@Override
						public void write(ResponseHeaderWriter responseHeaderWriter,
								StreamBuffer<ByteBuffer> headResponseBuffer) {

							// Easy access to servicer
							SslSocketServicer servicer = SslSocketServicer.this;

							// Process request on socket thread
							servicer.requestHandler.execute(() -> {
								servicer.runSafe(() -> {

									// Determine if connection terminated
									if (servicer.isTerminated) {

										// No connection, so discard the response
										StreamBufferUtil.releaseUnwritten(headResponseBuffer);

										// Notify response written, so the request buffers are
										// released once all requests have written their response
										sslRequest.responseWriter.write(null, null);
										return;
									}

									// Register the response for request
									sslRequest.responseHeaderWriter = responseHeaderWriter;
									sslRequest.headResponseBuffer = headResponseBuffer;

									// Process SSL responses in order
									Iterator<SslRequest> iterator = servicer.sslRequests.iterator();
									while (iterator.hasNext()) {
										SslRequest completeRequest = iterator.next();

										// Determine if request is complete
										if ((completeRequest.responseHeaderWriter == null)
												&& (completeRequest.headResponseBuffer == null)) {
											return; // request not complete
										}

										// Release the previous request buffers
										while (completeRequest.releaseRequestBuffers != null) {
											StreamBuffer<ByteBuffer> release = completeRequest.releaseRequestBuffers;
											completeRequest.releaseRequestBuffers = completeRequest.releaseRequestBuffers.next;
											release.release();
										}

										// Include header information
										if (completeRequest.responseHeaderWriter != null) {
											completeRequest.prepareHeadBuffer = servicer.bufferPool
													.getPooledStreamBuffer();
											completeRequest.responseHeaderWriter
													.write(completeRequest.prepareHeadBuffer, servicer.bufferPool);
										}

										// Append the response buffers
										if (completeRequest.prepareHeadBuffer == null) {
											// Only response buffers (no header)
											completeRequest.prepareHeadBuffer = completeRequest.headResponseBuffer;
										} else {
											// Append response buffers to header
											StreamBuffer<ByteBuffer> responseTail = completeRequest.prepareHeadBuffer;
											while (responseTail.next != null) {
												responseTail = responseTail.next;
											}
											responseTail.next = completeRequest.headResponseBuffer;
										}
										completeRequest.headResponseBuffer = null; // included in response

										// Prepare the response buffers for writing
										StreamBuffer<ByteBuffer> buffer = completeRequest.prepareHeadBuffer;
										while (buffer != null) {
											if (buffer.pooledBuffer != null) {
												BufferJvmFix.flip(buffer.pooledBuffer);
											}
											buffer = buffer.next;
										}

										// Include the response
										if (servicer.currentAppToWrapBuffer == null) {
											// Only response to wrap
											servicer.currentAppToWrapBuffer = completeRequest.prepareHeadBuffer;
										} else {
											// Add to existing responses
											StreamBuffer<ByteBuffer> responseTail = servicer.currentAppToWrapBuffer;
											while (responseTail.next != null) {
												responseTail = responseTail.next;
											}
											responseTail.next = completeRequest.prepareHeadBuffer;
										}

										// Remove the request, as included
										iterator.remove();

										// Write the response
										servicer.process(completeRequest.responseWriter);
									}
								});
							});
						}

						@Override
						public void closeConnection(Throwable failure) {
							SslSocketServicer.this.requestHandler.closeConnection(failure);
						}
					});

				} catch (Throwable ex) {
					// Failure in servicing, so close connection
					this.requestHandler.closeConnection(ex);
					return; // closing connection, so no process management
				}
			});

			// Return the process manager
			return processManager[0];
		}

		/*
		 * ================== SocketRunnable =======================
		 */

		@Override
		public void run() throws Throwable {
			this.runSafe(() -> {
				return this.process(null);
			});
		}

		/**
		 * Processes the data.
		 * 
		 * @param responseWriter {@link ResponseWriter} to use in sending the response.
		 * @return Possible {@link SslRunnable} to be executed (outside locking).
		 *         Necessary to do outside locks due to {@link ThreadLocalAwareTeam}
		 *         blocking it's execution until complete and can't provide response
		 *         back on different {@link Thread} when this {@link Thread} locked.
		 */
		private SslRunnable process(ResponseWriter responseWriter) {

			try {

				// Do not process if failure
				if (this.failure != null) {
					return null;
				}

				// Do not process if connection terminated
				if (this.isTerminated) {
					return null;
				}

				// Do not process if a task is being run
				if (this.sslRunnable != null) {
					return null;
				}

				// Process until not able to process further
				for (;;) {

					// Process based on state of engine
					boolean isInputData = false;
					boolean isOutputData = false;
					HandshakeStatus handshakeStatus = this.engine.getHandshakeStatus();
					switch (handshakeStatus) {

					case NEED_UNWRAP:
						// Ensure have data to unwrap
						if (this.socketToUnwrapBuffers.size() == 0) {
							return null; // must have data available to unwrap

						} else {
							// Unwrap the input data
							isInputData = true;
						}
						break;

					case NEED_UNWRAP_AGAIN:
						// Must unwrap again
						isInputData = true;
						break;

					case NEED_WRAP:
						// Must always output data if required
						isOutputData = true;
						break;

					case NEED_TASK:
						// Trigger processing of the delegated task
						this.sslRunnable = new SslRunnable(this.engine.getDelegatedTask(), this);
						return this.sslRunnable; // Must wait on task to complete

					case NOT_HANDSHAKING:
						// Flag data to process.
						// Further data is not decrypted for the delegate while the delegate is:
						// - servicing data (here to write the response of a request it is handling)
						// - not handling further requests from the data it already has, as reading
						// is halted
						// The data is kept. It is decrypted once the delegate has serviced the data
						// it already has (after it returns from servicing, or on resume).
						isInputData = (this.socketToUnwrapBuffers.size() > 0) && (!this.isDelegateServicing)
								&& this.requestHandler.isReadingInput();
						isOutputData = (this.currentAppToWrapBuffer != null);
						if ((!isInputData) && (!isOutputData)) {
							return null; // no data to process
						}
						break;

					case FINISHED:
					default:
						// Should only be in above states
						throw new IllegalStateException(
								"Illegal " + SSLEngine.class.getSimpleName() + " handshake state " + handshakeStatus);
					}

					// Obtain the SSL session
					SSLSession session = this.engine.getSession();

					// Handle actions
					if (isInputData) {
						// Handle inputting data

						// Obtain the read data
						ByteBuffer readBuffer;
						if (this.socketToUnwrapBuffers.size() == 1) {
							// Just the one read buffer
							readBuffer = this.socketToUnwrapBuffers.removeFirst();
						} else {
							// Must combine all input buffers
							int appToWrapLength = 0;
							for (ByteBuffer buffer : this.socketToUnwrapBuffers) {
								appToWrapLength += buffer.remaining();
							}
							readBuffer = ByteBuffer.allocate(appToWrapLength);
							for (ByteBuffer buffer : this.socketToUnwrapBuffers) {
								readBuffer.put(buffer);
							}
							BufferJvmFix.flip(readBuffer);
							this.socketToUnwrapBuffers.clear();
						}

						// Obtain the unwrap to application buffer
						if (this.currentUnwrapToAppBuffer == null) {
							// Must have buffer
							this.newUnwrapToAppBuffer();

						} else if (this.currentUnwrapToAppBuffer.pooledBuffer.remaining() == 0) {
							// Buffer full, so require new buffer
							this.retireUnwrapToAppBuffer();
							this.newUnwrapToAppBuffer();
						}
						ByteBuffer unwrapBuffer = this.currentUnwrapToAppBuffer.pooledBuffer;

						// Unwrap the socket data for the application
						// (appends to the data already in the buffer)
						SSLEngineResult sslEngineResult = this.engine.unwrap(readBuffer, unwrapBuffer);
						Status status = sslEngineResult.getStatus();

						// Handle not enough space remaining in buffer for application data
						if ((status == Status.BUFFER_OVERFLOW) && (BufferJvmFix.position(unwrapBuffer) > 0)) {
							// Buffer contains data of requests, so attempt with new buffer
							this.retireUnwrapToAppBuffer();
							this.newUnwrapToAppBuffer();
							unwrapBuffer = this.currentUnwrapToAppBuffer.pooledBuffer;
							sslEngineResult = this.engine.unwrap(readBuffer, unwrapBuffer);
							status = sslEngineResult.getStatus();
						}
						if (status == Status.BUFFER_OVERFLOW) {
							// Pooled buffer too small (empty so no data to keep)
							this.currentUnwrapToAppBuffer.release();
							this.currentUnwrapToAppBuffer = null;

							// Create buffer with enough space
							int applicationBufferSize = session.getApplicationBufferSize();
							byte[] applicationData = new byte[applicationBufferSize];
							this.currentUnwrapToAppBuffer = new ServiceUnpooledStreamBuffer(
									this.bufferPool.getUnpooledStreamBuffer(ByteBuffer.wrap(applicationData)));
							this.isUnwrapToAppBufferServiced = false;
							unwrapBuffer = this.currentUnwrapToAppBuffer.pooledBuffer;

							// Unwrap the data
							sslEngineResult = this.engine.unwrap(readBuffer, unwrapBuffer);
							status = sslEngineResult.getStatus();
						}

						// Determine if consumed all data
						if (readBuffer.remaining() != 0) {
							// Keep track of buffer (for next unwrap)
							this.socketToUnwrapBuffers.addLast(readBuffer);
						}

						// Process based on status
						switch (status) {
						case BUFFER_UNDERFLOW:
							// Need further data
							return null;

						case OK:
							// Handle any unwrapped data
							int bytesUnwrapped = sslEngineResult.bytesProduced();
							if (bytesUnwrapped > 0) {

								// Determine if first data of the buffer
								boolean isNewBuffer = !this.isUnwrapToAppBufferServiced;
								this.isUnwrapToAppBufferServiced = true;

								// Service the request.
								// Buffer is not released, as the servicer (and its requests) continue to
								// reference the data. Further data is appended to the buffer until full.
								// Once full, it is released when the requests using it have responded.
								this.isDelegateServicing = true;
								try {
									this.delegateSocketServicer.service(this.currentUnwrapToAppBuffer,
											bytesUnwrapped, isNewBuffer);
								} finally {
									this.isDelegateServicing = false;
								}
							}
							break;

						case CLOSED:
							// Should be no application input data on close.
							// Determine if in close handshake.
							HandshakeStatus closeHandshakeStatus = this.engine.getHandshakeStatus();
							switch (closeHandshakeStatus) {
							case NEED_TASK:
							case NEED_UNWRAP:
							case NEED_WRAP:
								// Allow close handshake to proceed
								break;
							case NOT_HANDSHAKING:
								// Close handshake complete, close connection
								this.requestHandler.closeConnection(null);
								return null; // closed, no further interaction
							default:
								throw new IllegalStateException("Unknown status " + status);
							}
							break;
						default:
							throw new IllegalStateException("Unknown unwrap status " + status);
						}
					}

					if (isOutputData) {
						// Handle outputting data

						// Ensure app buffer to write (as could be handshake output)
						if (this.currentAppToWrapBuffer == null) {
							this.currentAppToWrapBuffer = this.bufferPool
									.getUnpooledStreamBuffer(ByteBuffer.allocate(0));
						}

						// Wrap all the data
						Status status = Status.OK;
						ByteBuffer appToWrapBuffer;
						StreamBuffer<ByteBuffer> responseHead = null;
						StreamBuffer<ByteBuffer> responseTail = null;
						while (this.currentAppToWrapBuffer != null) {

							// Obtain the response stream buffer
							StreamBuffer<ByteBuffer> wrapToResponseBuffer = this.bufferPool.getPooledStreamBuffer();

							// Determine if file buffer
							SSLEngineResult sslEngineResult;
							StreamBuffer<ByteBuffer> fileContents;
							long fileBytesCount;
							if (this.currentAppToWrapBuffer.fileBuffer != null) {
								// Obtain the file content
								FileBuffer fileBuffer = this.currentAppToWrapBuffer.fileBuffer;

								// Obtain the app to wrap buffer
								fileContents = this.bufferPool.getPooledStreamBuffer();
								appToWrapBuffer = fileContents.pooledBuffer;

								// Obtain the position and count
								long position = fileBuffer.position + fileBuffer.bytesWritten;
								fileBytesCount = (fileBuffer.count < 0 ? fileBuffer.file.size() - fileBuffer.position
										: fileBuffer.count);
								long count = fileBytesCount - fileBuffer.bytesWritten;

								// Read bytes from file
								int bytesRead;
								try {
									bytesRead = fileBuffer.file.read(appToWrapBuffer, position);
								} catch (ClosedChannelException ex) {
									// Ensure release buffer
									fileContents.release();

									// Propagate
									throw ex;
								}
								BufferJvmFix.flip(appToWrapBuffer);
								if (bytesRead > count) {
									// Truncate off additional read data
									BufferJvmFix.limit(appToWrapBuffer, (int) count);
								}

							} else {
								// Obtain the Pooled / Unpooled application data
								fileContents = null;
								fileBytesCount = -1;
								appToWrapBuffer = (this.currentAppToWrapBuffer.pooledBuffer != null)
										? this.currentAppToWrapBuffer.pooledBuffer
										: this.currentAppToWrapBuffer.unpooledByteBuffer;
							}

							// Wrap the written data.
							// The engine only wraps into a buffer with space for its largest packet
							// (about 16.7KB, where pooled buffers are 8KB by default). When the pooled
							// buffer is smaller, wrap into the scratch buffer of the thread and copy
							// the packet to pooled buffers. Otherwise, the wrap fails for lack of space
							// and is undertaken again with a newly allocated buffer for every packet.
							int packetBufferSize = session.getPacketBufferSize();
							if (wrapToResponseBuffer.pooledBuffer.remaining() >= packetBufferSize) {
								// Wrap straight into the pooled buffer
								sslEngineResult = this.engine.wrap(appToWrapBuffer, wrapToResponseBuffer.pooledBuffer);
							} else {
								// Wrap via the scratch buffer
								ByteBuffer scratch = getWrapScratchBuffer(packetBufferSize);
								sslEngineResult = this.engine.wrap(appToWrapBuffer, scratch);
								int packetLength = BufferJvmFix.position(scratch);
								if (packetLength > 0) {
									int pooledBufferSize = wrapToResponseBuffer.pooledBuffer.remaining();
									if (packetLength <= (pooledBufferSize * MAX_POOLED_BUFFERS_PER_PACKET)) {
										// Copy the packet to pooled buffers
										StreamBuffer.write(scratch.array(), 0, packetLength, wrapToResponseBuffer,
												this.bufferPool);
									} else {
										// Pooled buffers too small for the packet, so use buffer of packet size
										wrapToResponseBuffer.release();
										wrapToResponseBuffer = this.bufferPool.getUnpooledStreamBuffer(
												ByteBuffer.wrap(Arrays.copyOf(scratch.array(), packetLength)));
									}
								}
							}

							// Handle underflow / overflow
							status = sslEngineResult.getStatus();
							switch (status) {
							case BUFFER_OVERFLOW:

								// Not enough space on buffer, so release it
								wrapToResponseBuffer.release();

								// Create buffer with enough space (packet size may have changed)
								wrapToResponseBuffer = this.bufferPool.getUnpooledStreamBuffer(
										ByteBuffer.allocate(this.engine.getSession().getPacketBufferSize()));

								// Wrap the data
								sslEngineResult = this.engine.wrap(appToWrapBuffer,
										wrapToResponseBuffer.unpooledByteBuffer);

								// Prepare for writing
								BufferJvmFix.flip(wrapToResponseBuffer.unpooledByteBuffer);

							default:
								// Carry on to process
								break;
							}

							// Determine if stream buffer written
							boolean isStreamBufferWritten;
							if (fileContents != null) {
								// Release the file contents (as written)
								fileContents.release();

								// Increment the number of bytes read from file
								int bytesConsumed = sslEngineResult.bytesConsumed();
								FileBuffer fileBuffer = this.currentAppToWrapBuffer.fileBuffer;
								fileBuffer.bytesWritten += bytesConsumed;
								isStreamBufferWritten = (fileBuffer.bytesWritten == fileBytesCount);

								// Callback once stream buffer written
								if ((isStreamBufferWritten) && (fileBuffer.callback != null)) {
									fileBuffer.callback.complete(fileBuffer.file, true);
								}

							} else {
								// Determine if pooled / unpooled written
								isStreamBufferWritten = (appToWrapBuffer.remaining() == 0);
							}

							// Handle wrap
							status = sslEngineResult.getStatus();
							switch (status) {
							case OK:
							case CLOSED:
								// Include buffer in response
								if (responseHead == null) {
									// First buffer
									responseHead = wrapToResponseBuffer;
									responseTail = wrapToResponseBuffer;
								} else {
									// Append
									responseTail.next = wrapToResponseBuffer;
									responseTail = wrapToResponseBuffer;
								}
								// (packet may be over multiple pooled buffers)
								while (responseTail.next != null) {
									responseTail = responseTail.next;
								}
								break;

							default:
								throw new IllegalStateException("Unknown wrap status " + status);
							}

							// Move to next buffer, only if written all
							if (isStreamBufferWritten) {

								// Move to next buffer to wrap
								StreamBuffer<ByteBuffer> release = this.currentAppToWrapBuffer;
								this.currentAppToWrapBuffer = this.currentAppToWrapBuffer.next;

								// Release application data buffer (after move)
								release.release();
							}

						}

						// Send the response
						if (responseWriter != null) {
							// Write data for the response
							responseWriter.write(null, responseHead);

						} else {
							// Send the handshake data immediately
							this.requestHandler.sendImmediateData(responseHead);
						}

						// Determine if in close handshake
						if (status == Status.CLOSED) {
							HandshakeStatus closeHandshakeStatus = this.engine.getHandshakeStatus();
							switch (closeHandshakeStatus) {
							case NEED_TASK:
							case NEED_UNWRAP:
							case NEED_WRAP:
								// Allow close handshake to proceed
								break;
							case NOT_HANDSHAKING:
								// Close complete, close connection
								this.requestHandler.closeConnection(null);
								return null; // closed, no further processing
							default:
								throw new IllegalStateException("Unknown status " + status);
							}
							break;
						}
					}
				}

			} catch (Throwable ex) {
				// Record failure of processing to fail further interaction
				if (ex instanceof IOException) {
					this.failure = (IOException) ex;
				} else {
					this.failure = new IOException(ex);
				}

				// Log SSL failure
				if (LOGGER.isLoggable(Level.INFO)) {
					LOGGER.log(Level.INFO, "Failure in SSL connection", ex);
				}

				// Failure, so close connection
				this.requestHandler.closeConnection(ex);
			}

			// Should only be here on failure
			return null;
		}
	}

	/**
	 * SSL request.
	 */
	private static class SslRequest {

		/**
		 * {@link ResponseWriter} for the request.
		 */
		private final ResponseWriter responseWriter;

		/**
		 * Head {@link StreamBuffer} to the linked list of {@link StreamBuffer}
		 * instances containing request {@link StreamBuffer} instances to release on
		 * response. May be <code>null</code>.
		 */
		private StreamBuffer<ByteBuffer> releaseRequestBuffers;

		/**
		 * {@link ResponseHeaderWriter}.
		 */
		private ResponseHeaderWriter responseHeaderWriter = null;

		/**
		 * Head {@link StreamBuffer} to the linked list of {@link StreamBuffer}
		 * instances for the response.
		 */
		private StreamBuffer<ByteBuffer> headResponseBuffer = null;

		/**
		 * Head {@link StreamBuffer} to the linked list of {@link StreamBuffer}
		 * instances for preparing the complete response.
		 */
		private StreamBuffer<ByteBuffer> prepareHeadBuffer = null;

		/**
		 * Instantiate.
		 * 
		 * @param releaseRequestBuffers Head {@link StreamBuffer} to the linked list of
		 *                              {@link StreamBuffer} instances containing
		 *                              request {@link StreamBuffer} instances to
		 *                              release on response. May be <code>null</code>.
		 * @param reponseWriter         {@link ResponseWriter}.
		 */
		private SslRequest(StreamBuffer<ByteBuffer> releaseRequestBuffers, ResponseWriter reponseWriter) {
			this.responseWriter = reponseWriter;
			this.releaseRequestBuffers = releaseRequestBuffers;
		}
	}

	/**
	 * Wraps the SSL {@link Runnable} to be executed.
	 */
	private static class SslRunnable implements Runnable {

		/**
		 * Actual SSL task to be run.
		 */
		private final Runnable task;

		/**
		 * {@link SslSocketServicer}.
		 */
		private final SslSocketServicerFactory<?>.SslSocketServicer sslSocketServicer;

		/**
		 * Initiate.
		 * 
		 * @param task              SSL task to be run.
		 * @param sslSocketServicer {@link SslSocketServicer}.
		 */
		private SslRunnable(Runnable task, SslSocketServicerFactory<?>.SslSocketServicer sslSocketServicer) {
			this.task = task;
			this.sslSocketServicer = sslSocketServicer;
		}

		/*
		 * =============== Runnable ===========================
		 */

		@Override
		public void run() {
			try {
				// Run task and ensure notify when complete
				this.task.run();

			} catch (Throwable ex) {
				// Flag failure in running task
				synchronized (this.sslSocketServicer) {
					this.sslSocketServicer.failure = new IOException("SSL delegated runnable failed", ex);
				}

			} finally {

				// Finished processing SSL task
				synchronized (this.sslSocketServicer) {
					this.sslSocketServicer.sslRunnable = null;
				}

				// Continue processing request
				this.sslSocketServicer.requestHandler.execute(this.sslSocketServicer);
			}
		}
	}

	/**
	 * Need to adapt unpooled {@link StreamBuffer} to pooled {@link StreamBuffer} to
	 * service.
	 */
	private static class ServiceUnpooledStreamBuffer extends StreamBuffer<ByteBuffer> {

		/**
		 * Unpooled {@link StreamBuffer}.
		 */
		private final StreamBuffer<ByteBuffer> unpooledStreamBuffer;

		/**
		 * Instantiate.
		 * 
		 * @param unpooledStreamBuffer Unpooled {@link StreamBuffer}.
		 */
		public ServiceUnpooledStreamBuffer(StreamBuffer<ByteBuffer> unpooledStreamBuffer) {
			super(unpooledStreamBuffer.unpooledByteBuffer, null, null);
			this.unpooledStreamBuffer = unpooledStreamBuffer;
		}

		/*
		 * ===================== StreamBuffer ==============================
		 */

		@Override
		public boolean write(byte datum) {
			throw new IllegalStateException("Should only read from " + this.getClass().getSimpleName());
		}

		@Override
		public int write(byte[] data, int offset, int length) {
			throw new IllegalStateException("Should only read from " + this.getClass().getSimpleName());
		}

		@Override
		public void release() {
			this.unpooledStreamBuffer.release();
		}
	}

}
