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

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.CancelledKeyException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.Pipe;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.officefloor.frame.api.manage.ProcessManager;
import net.officefloor.server.stream.BufferJvmFix;
import net.officefloor.frame.api.clock.Clock;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.StreamBufferUtil;
import net.officefloor.server.stream.StreamBuffer.FileBuffer;
import net.officefloor.server.stream.StreamBufferPool;

/**
 * Manages the {@link Socket} interaction.
 * 
 * @author Daniel Sagenschneider
 */
public class SocketManager {

	/**
	 * Default {@link ServerSocket} backlog size.
	 */
	public static final int DEFAULT_SERVER_SOCKET_BACKLOG_SIZE = 8192;

	/**
	 * {@link ThreadLocal} to determine if {@link SocketListener} {@link Thread}.
	 */
	private static final ThreadLocal<SocketListener> threadSocketLister = new ThreadLocal<>();

	/**
	 * {@link Logger}.
	 */
	private static final Logger LOGGER = Logger.getLogger(SocketManager.class.getName());

	/**
	 * {@link ByteBuffer} to send to on {@link Pipe} to notify.
	 */
	private static final ByteBuffer NOTIFY_BUFFER = ByteBuffer.wrap(new byte[] { 1 });

	/**
	 * {@link SocketListener} instances.
	 */
	private final SocketListener[] listeners;

	/**
	 * Index of the next {@link SocketListener} for handling the listening of a
	 * {@link ServerSocketChannel}.
	 */
	private int nextServerSocketListener = 0;

	/**
	 * Index of the next {@link SocketListener} for a new {@link Socket}.
	 */
	private final AtomicInteger nextSocketListener = new AtomicInteger(0);

	/**
	 * Bound {@link ServerSocket} instances.
	 */
	private final List<ServerSocket> boundServerSockets = new ArrayList<>();

	/**
	 * Obtains the max direct memory.
	 * 
	 * @return Max direct memory.
	 */
	public static long getMaxDirectMemory() {
		long maxDirectMemory = 0;

		// VM.maxDirectMemory() is most accurate
		try {
			// IBM J9 / Eclipse OpenJ9 does not provide correct value
			String vmName = System.getProperty("java.vm.name", "").toLowerCase();
			if (!vmName.startsWith("ibm j9") && !vmName.startsWith("eclipse openj9")) {

				// Attempt to obtain the VM class
				Class<?> vmClass = null;
				FOUND_VM: for (String vmClassName : new String[] { "jdk.internal.misc.VM", "sun.misc.VM" }) {
					try {
						vmClass = Class.forName(vmClassName, true, ClassLoader.getSystemClassLoader());
						break FOUND_VM;
					} catch (Throwable ignore) {
						// ignore
					}
				}
				if (vmClass != null) {
					Method m = vmClass.getDeclaredMethod("maxDirectMemory");
					maxDirectMemory = ((Number) m.invoke(null)).longValue();
				}
			}
		} catch (Throwable ignored) {
			// ignore
		}
		if (maxDirectMemory > 0) {
			return maxDirectMemory;
		}

		// Determine if configured
		try {
			Pattern maxDirectMemorySizePattern = Pattern
					.compile("\\s*-XX:MaxDirectMemorySize\\s*=\\s*([0-9]+)\\s*([kKmMgG]?)\\s*$");
			NEXT_INPUT: for (String inputArgument : ManagementFactory.getRuntimeMXBean().getInputArguments()) {

				// Determine if max directory memory argument
				Matcher match = maxDirectMemorySizePattern.matcher(inputArgument);
				if (!match.matches()) {
					continue NEXT_INPUT;
				}

				// Parse out the max direct memory
				maxDirectMemory = Long.parseLong(match.group(1));
				switch (match.group(2).charAt(0)) {
				case 'k':
				case 'K':
					maxDirectMemory *= 1024;
					break;
				case 'm':
				case 'M':
					maxDirectMemory *= 1024 * 1024;
					break;
				case 'g':
				case 'G':
					maxDirectMemory *= 1024 * 1024 * 1024;
					break;
				default:
					break;
				}
			}
		} catch (Throwable ignore) {
			// ignore
		}
		if (maxDirectMemory > 0) {
			return maxDirectMemory;
		}

		// Finally, fall back to max direct memory matching max memory
		return getMaxHeapMemory();
	}

	/**
	 * Obtains the max heap memory.
	 * 
	 * @return Max heap memory.
	 */
	public static long getMaxHeapMemory() {
		return Runtime.getRuntime().maxMemory();
	}

	/**
	 * Instantiate.
	 * 
	 * @param listenerCount           Number of {@link SocketListener} instances.
	 * @param socketReceiveBufferSize Receive buffer size for the {@link Socket}.
	 * @param maxReadsOnSelect        Maximum number of reads per
	 *                                {@link SocketChannel} per select. The
	 *                                {@link Selector} has locking overheads that
	 *                                slow performance. By undertaking multiple
	 *                                reads on the {@link SocketChannel} it makes
	 *                                draining and servicing more efficient (and
	 *                                subsequently faster). This also allows the
	 *                                {@link StreamBuffer} sizes to be smaller than
	 *                                the receive {@link Socket} buffer size (but
	 *                                still maintain efficiency).
	 * @param maxActiveSocketRequests Maximum number of active {@link SocketRequest}
	 *                                instances per accepted {@link Socket}.
	 * @param bufferPool              {@link StreamBufferPool}.
	 * @param socketSendBufferSize    Send buffer size for the {@link Socket}.
	 * @throws IOException If fails to initialise {@link Socket} management.
	 */
	public SocketManager(int listenerCount, int socketReceiveBufferSize, int maxReadsOnSelect,
			int maxActiveSocketRequests, StreamBufferPool<ByteBuffer> bufferPool, int socketSendBufferSize)
			throws IOException {
		this(listenerCount, socketReceiveBufferSize, maxReadsOnSelect, maxActiveSocketRequests, bufferPool,
				socketSendBufferSize, 0, null);
	}

	/**
	 * Instantiate.
	 * 
	 * @param listenerCount           Number of {@link SocketListener} instances.
	 * @param socketReceiveBufferSize Receive buffer size for the {@link Socket}.
	 * @param maxReadsOnSelect        Maximum number of reads per
	 *                                {@link SocketChannel} per select.
	 * @param maxActiveSocketRequests Maximum number of active {@link SocketRequest}
	 *                                instances per accepted {@link Socket}.
	 * @param bufferPool              {@link StreamBufferPool}.
	 * @param socketSendBufferSize    Send buffer size for the {@link Socket}.
	 * @param idleTimeout             Seconds a connection may be idle before it is
	 *                                closed. A connection is idle while it has no
	 *                                request being serviced and no data is received
	 *                                from nor sent to the client. <code>0</code>
	 *                                (or negative) to not close idle connections.
	 * @param clock                   {@link Clock} providing the current time in
	 *                                seconds, to determine if a connection is idle.
	 *                                May be <code>null</code> if not closing idle
	 *                                connections.
	 * @throws IOException If fails to initialise {@link Socket} management.
	 */
	public SocketManager(int listenerCount, int socketReceiveBufferSize, int maxReadsOnSelect,
			int maxActiveSocketRequests, StreamBufferPool<ByteBuffer> bufferPool, int socketSendBufferSize,
			long idleTimeout, Clock<Long> clock) throws IOException {

		// Create the listeners
		this.listeners = new SocketListener[listenerCount];
		for (int i = 0; i < listeners.length; i++) {
			listeners[i] = new SocketListener(socketReceiveBufferSize, maxReadsOnSelect, maxActiveSocketRequests,
					bufferPool, socketSendBufferSize, idleTimeout, clock);
		}
	}

	/**
	 * Terminates the {@link SelectionKey}.
	 * 
	 * @param isShuttingDown Indicates if shutting down.
	 * @param selectionKey   {@link SelectionKey}.
	 * @param socketListener {@link SocketListener}.
	 * @param cause          Possible cause of terminating the connection. May be
	 *                       <code>null</code>.
	 */
	private static final void terminteSelectionKey(boolean isShuttingDown, SelectionKey selectionKey,
			SocketListener socketListener, Throwable cause) {

		// Only terminate if shutting down or connection to terminate
		Object attachment = selectionKey.attachment();
		if ((!isShuttingDown) && (!(attachment instanceof AcceptedSocketServicer))) {
			return; // not shutting down, so do not terminate control handlers
		}

		// Determine (and possibly log) cause of termination
		if (cause != null) {
			try {
				throw cause;
			} catch (CancelledKeyException | ClosedChannelException ex) {
				// terminating, so ignore already closed
			} catch (IOException ex) {
				// Issue with connection, clean up and continue
				String message = ex.getMessage();
				switch (message == null ? "" : message) {
				case "Connection reset by peer":
				case "Connection reset":
				case "Broken pipe":
					LOGGER.log(Level.FINE, "Client terminated connection");
					break;
				default:
					LOGGER.log(Level.WARNING, "I/O failure with connection", ex);
				}
			} catch (Throwable ex) {
				LOGGER.log(Level.WARNING, "Failure with connection", ex);
			}
		}

		// Terminate the connection
		try {
			selectionKey.channel().close();
		} catch (IOException ex) {
			// consider already closed
		} finally {
			try {
				// Ensure cancel the key
				selectionKey.cancel();
			} finally {

				// Release the stream buffers (if safe, otherwise GC)
				if (socketListener.isSocketListenerThread()) {
					if (attachment instanceof AcceptedSocketServicer) {
						// Connection (keeps buffers of requests still being serviced)
						AcceptedSocketServicer<?> acceptedSocket = (AcceptedSocketServicer<?>) attachment;
						acceptedSocket.terminate(isShuttingDown);

					} else if (attachment instanceof AbstractReadHandler) {
						AbstractReadHandler handler = (AbstractReadHandler) attachment;
						handler.releaseStreamBuffers();
					}
				} else {
					// Log that unable to release buffers
					LOGGER.log(Level.WARNING, "Unable to release buffers as not on socket thread ("
							+ Thread.currentThread().getName() + ")");
				}
			}
		}
	}

	/**
	 * Obtains the {@link Runnable} instances to be executed for this
	 * {@link SocketManager}.
	 * 
	 * @return {@link Runnable} instances to be executed for this
	 *         {@link SocketManager}.
	 */
	public final Runnable[] getRunnables() {
		return this.listeners;
	}

	/**
	 * Binds a {@link ServerSocket} to be serviced.
	 *
	 * @param <R>                     Request type.
	 * @param port                    Port for the {@link ServerSocket}.
	 * @param serverSocketDecorator   Optional {@link ServerSocketDecorator}. May be
	 *                                <code>null</code>.
	 * @param acceptedSocketDecorator Optional {@link AcceptedSocketDecorator}. May
	 *                                be <code>null</code>.
	 * @param socketServicerFactory   {@link SocketServicerFactory} to service
	 *                                accepted connections.
	 * @param requestServicerFactory  {@link RequestServicerFactory} to service
	 *                                requests on the {@link Socket}.
	 * @return Bound {@link ServerSocket}.
	 * @throws IOException If fails to bind the {@link ServerSocket}.
	 */
	public synchronized final <R> ServerSocket bindServerSocket(int port, ServerSocketDecorator serverSocketDecorator,
			AcceptedSocketDecorator acceptedSocketDecorator, SocketServicerFactory<R> socketServicerFactory,
			RequestServicerFactory<R> requestServicerFactory) throws IOException {

		// Spread acceptances listening across the listeners
		int next = this.nextServerSocketListener;
		this.nextServerSocketListener = (this.nextServerSocketListener + 1) % this.listeners.length;

		// Register server socket listening
		ServerSocket serverSocket = this.listeners[next].bindServerSocket(port, serverSocketDecorator,
				acceptedSocketDecorator, socketServicerFactory, requestServicerFactory);
		this.boundServerSockets.add(serverSocket);

		// Return the server socket
		return serverSocket;
	}

	/**
	 * Shuts down this {@link SocketManager}. This involves closing all
	 * {@link Socket} instances being managed and stopping the
	 * {@link SocketListener} instances.
	 * 
	 * @throws IOException If fails to shutdown this {@link SocketManager}.
	 */
	public synchronized final void shutdown() throws IOException {

		// Close the server sockets
		for (ServerSocket socket : this.boundServerSockets) {
			socket.close();
		}

		// Stop listening on sockets
		for (int i = 0; i < this.listeners.length; i++) {
			this.listeners[i].shutdown();
		}

		// Wait until all listeners are shutdown
		long startTime = System.currentTimeMillis();
		for (int i = 0; i < this.listeners.length; i++) {
			while (this.listeners[i].selector.isOpen()) {

				// Determine if timed out
				if (System.currentTimeMillis() > (startTime + 10000)) {
					throw new IOException(
							"Timed out waiting on " + SocketListener.class.getSimpleName() + " to shutdown");
				}

				// Allow some time to shutdown
				try {
					this.wait(10);
				} catch (InterruptedException ex) {
					LOGGER.log(Level.WARNING, "Thread interrupted waiting on listeners to shutdown");
				}
			}
		}
	}

	/**
	 * Manages an accepted {@link Socket}.
	 * 
	 * @param acceptedSocket {@link AcceptedSocketServicer}.
	 * @throws IOException If fails to managed the {@link AcceptedSocketServicer}.
	 */
	private final <R> void manageAcceptedSocket(AcceptedSocket<R> acceptedSocket) throws IOException {

		// Spread the connections across the listeners
		int next = this.nextSocketListener.getAndAccumulate(1,
				(prev, increment) -> (prev + increment) % this.listeners.length);

		// Register connection with socket listener
		this.listeners[next].acceptSocketHandler.serviceAcceptedSocket(acceptedSocket);
	}

	/**
	 * Services the {@link Socket}.
	 * 
	 * @author Daniel Sagenschneider
	 */
	private class SocketListener implements Runnable {

		/**
		 * {@link StreamBufferPool}.
		 */
		private final StreamBufferPool<ByteBuffer> bufferPool;

		/**
		 * {@link Socket} receive buffer size.
		 */
		private final int socketReceiveBufferSize;

		/**
		 * Maximum number of reads per {@link SocketChannel} per select.
		 */
		private final int maxReadsOnSelect;

		/**
		 * Maximum number of active {@link SocketRequest} instances on a particular
		 * {@link Socket}.
		 */
		private final int maxActiveSocketRequests;

		/**
		 * Seconds a connection may be idle before it is closed. <code>0</code> to not
		 * close idle connections.
		 */
		private final long idleTimeout;

		/**
		 * {@link Clock} providing the current time in seconds. <code>null</code> if not
		 * closing idle connections.
		 */
		private final Clock<Long> clock;

		/**
		 * Time in seconds of the current select (only maintained if closing idle
		 * connections). This avoids obtaining the time on each read and write.
		 */
		private long currentTime = 0;

		/**
		 * {@link Socket} send buffer size.
		 */
		private final int socketSendBufferSize;

		/**
		 * Number of pooled {@link StreamBuffer} instances that fill the {@link Socket}
		 * send buffer. Determined on first use (<code>0</code> until then).
		 */
		private int socketSendBufferCount = 0;

		/**
		 * {@link Selector}.
		 */
		private final Selector selector;

		/**
		 * {@link AcceptSocketHandler}.
		 */
		private final AcceptSocketHandler acceptSocketHandler;

		/**
		 * {@link SocketRunnableHandler}.
		 */
		private final SocketRunnableHandler socketRunnableHandler;

		/**
		 * {@link SafeWriteSocketHandler}.
		 */
		private final SafeWriteSocketHandler safeWriteSocketHandler;

		/**
		 * {@link BulkFlushWritesHandler}.
		 */
		private final BulkFlushWritesHandler bulkFlushWritesHandler;

		/**
		 * Terminated connections that are keeping their request {@link StreamBuffer}
		 * instances, as they have requests still being serviced. Only accessed by the
		 * {@link SocketListener} {@link Thread}.
		 */
		private final Set<AcceptedSocketServicer<?>> terminatedServicingConnections = new HashSet<>();

		/**
		 * {@link SafeCloseConnectionHandler}.
		 */
		private final SafeCloseConnectionHandler safeCloseConnectionHandler;

		/**
		 * {@link ShutdownReadHandler}.
		 */
		private final ShutdownReadHandler shutdownHandler;

		/**
		 * {@link Pipe} to invoke to shutdown servicing.
		 */
		private final Pipe shutdownPipe;

		/**
		 * Indicates whether to shutdown.
		 */
		private boolean isShutdown = false;

		/**
		 * Instantiate.
		 * 
		 * @param socketReceiveBufferSize Receive buffer size for the {@link Socket}.
		 * @param maxReadsOnSelect        Maximum number of reads per
		 *                                {@link SocketChannel} per select.
		 * @param maxActiveSocketRequests Maximum number of active {@link SocketRequest}
		 *                                instances on a particular {@link Socket}.
		 * @param bufferPool              {@link StreamBufferPool}.
		 * @param socketSendBufferSize    Send buffer size for the {@link Socket}.
		 * @throws IOException If fails to establish necessary {@link Socket} and
		 *                     {@link Pipe} facilities.
		 */
		private SocketListener(int socketReceiveBufferSize, int maxReadsOnSelect, int maxActiveSocketRequests,
				StreamBufferPool<ByteBuffer> bufferPool, int socketSendBufferSize, long idleTimeout, Clock<Long> clock)
				throws IOException {
			this.idleTimeout = (clock == null) ? 0 : Math.max(0, idleTimeout);
			this.clock = clock;
			if (this.idleTimeout > 0) {
				this.currentTime = clock.getTime();
			}
			this.socketReceiveBufferSize = socketReceiveBufferSize;
			this.maxReadsOnSelect = maxReadsOnSelect;
			this.maxActiveSocketRequests = maxActiveSocketRequests;
			this.bufferPool = bufferPool;
			this.socketSendBufferSize = socketSendBufferSize;

			// Create the selector
			this.selector = Selector.open();

			// Create pipe to listen for accepted sockets
			Pipe acceptedSocketPipe = Pipe.open();
			acceptedSocketPipe.source().configureBlocking(false);
			this.acceptSocketHandler = new AcceptSocketHandler(acceptedSocketPipe, this,
					bufferPool.getPooledStreamBuffer());
			acceptedSocketPipe.source().register(this.selector, SelectionKey.OP_READ, this.acceptSocketHandler);

			// Create pipe to listen for socket runnables
			Pipe socketRunnablePipe = Pipe.open();
			socketRunnablePipe.source().configureBlocking(false);
			this.socketRunnableHandler = new SocketRunnableHandler(socketRunnablePipe,
					bufferPool.getPooledStreamBuffer());
			socketRunnablePipe.source().register(this.selector, SelectionKey.OP_READ, this.socketRunnableHandler);

			// Create pipe to listen for safe socket writing
			Pipe safeWriteSocketPipe = Pipe.open();
			safeWriteSocketPipe.source().configureBlocking(false);
			this.safeWriteSocketHandler = new SafeWriteSocketHandler(safeWriteSocketPipe,
					bufferPool.getPooledStreamBuffer());
			safeWriteSocketPipe.source().register(this.selector, SelectionKey.OP_READ, this.safeWriteSocketHandler);

			// Create pipe to bulk flush writes
			Pipe bulkFlushWritesPipe = Pipe.open();
			bulkFlushWritesPipe.source().configureBlocking(false);
			this.bulkFlushWritesHandler = new BulkFlushWritesHandler(bulkFlushWritesPipe,
					bufferPool.getPooledStreamBuffer());
			bulkFlushWritesPipe.source().register(this.selector, SelectionKey.OP_READ, this.bulkFlushWritesHandler);

			// Create pipe to listen for connection close
			Pipe safeCloseConectionPipe = Pipe.open();
			safeCloseConectionPipe.source().configureBlocking(false);
			this.safeCloseConnectionHandler = new SafeCloseConnectionHandler(safeCloseConectionPipe,
					bufferPool.getPooledStreamBuffer());
			safeCloseConectionPipe.source().register(this.selector, SelectionKey.OP_READ,
					this.safeCloseConnectionHandler);

			// Create pipe to listen for shutdown
			this.shutdownPipe = Pipe.open();
			this.shutdownPipe.source().configureBlocking(false);
			this.shutdownHandler = new ShutdownReadHandler(this.shutdownPipe.source(), this,
					bufferPool.getPooledStreamBuffer());
			this.shutdownPipe.source().register(this.selector, SelectionKey.OP_READ, this.shutdownHandler);
		}

		/**
		 * Binds the {@link SocketServicer} to the port.
		 * 
		 * @param port                    Port to bind the {@link SocketServicer}.
		 * @param serverSocketDecorator   Optional {@link ServerSocketDecorator}. May be
		 *                                <code>null</code>.
		 * @param acceptedSocketDecorator Optional {@link AcceptedSocketDecorator}. May
		 *                                be <code>null</code>.
		 * @param socketServicerFactory   {@link SocketServicerFactory}.
		 * @param requestServicerFactory  {@link RequestServicerFactory}.
		 * @return Bound {@link ServerSocket}.
		 * @throws IOException If fails to bind the {@link ServerSocket}.
		 */
		private final <R> ServerSocket bindServerSocket(int port, ServerSocketDecorator serverSocketDecorator,
				AcceptedSocketDecorator acceptedSocketDecorator, SocketServicerFactory<R> socketServicerFactory,
				RequestServicerFactory<R> requestServicerFactory) throws IOException {

			// Create the port socket address
			InetSocketAddress portAddress = new InetSocketAddress(port);

			// Quick start/stops can not clean socket so allow retry
			ServerSocketChannel channel = null;
			ServerSocket socket = null;
			BindException exception = null;
			int attempt = 0;
			do {
				// Setup for attempt
				attempt++;
				exception = null;

				// Create the Server Socket
				channel = ServerSocketChannel.open();
				try {
					channel.configureBlocking(false);
					socket = channel.socket();
					socket.setReuseAddress(true);
					socket.setReceiveBufferSize(this.socketReceiveBufferSize);
					int serverSocketBackLogSize = DEFAULT_SERVER_SOCKET_BACKLOG_SIZE;
					if (serverSocketDecorator != null) {
						// Override the defaults
						serverSocketBackLogSize = serverSocketDecorator.decorate(socket);
					}

					// Bind the Server Socket
					socket.bind(portAddress, serverSocketBackLogSize);

				} catch (BindException ex) {
					exception = ex;

					// Ensure clean up
					channel.close();
					socket.close();
					socket = null;

					// Allow some time for address to release
					try {
						Thread.sleep(10);
					} catch (InterruptedException interupted) {
						throw new IOException(interupted);
					}
				}
			} while ((socket == null) && (attempt < 3));

			// Ensure propagate failure
			if (exception != null) {
				throw exception;
			}

			// Ensure have accepted socket decorator
			if (acceptedSocketDecorator == null) {
				acceptedSocketDecorator = (undecorated) -> {
				};
			}

			// Register the channel with the selector
			channel.register(this.selector, SelectionKey.OP_ACCEPT, new AcceptHandler<R>(channel,
					acceptedSocketDecorator, socketServicerFactory, requestServicerFactory));

			// Return the server socket
			return socket;
		}

		/**
		 * <p>
		 * Closes the idle connections.
		 * <p>
		 * A connection is idle if it has no request being serviced and there has been
		 * no activity for the idle timeout. This covers the client:
		 * <ul>
		 * <li>keeping the connection open without sending a request</li>
		 * <li>sending only part of a request</li>
		 * <li>not reading the responses</li>
		 * <li>not closing the connection, once notified there are no further
		 * responses</li>
		 * </ul>
		 * <p>
		 * A connection with a request being serviced is not idle, as the request may
		 * take longer than the idle timeout to service.
		 */
		private final void closeIdleConnections() {

			// Only invoked by Socket Listener thread

			// Obtain the idle connections
			// (terminated after, to not change the keys while iterating over them)
			List<SelectionKey> idleKeys = null;
			for (SelectionKey key : this.selector.keys()) {
				Object attachment = key.attachment();
				if (!(attachment instanceof AcceptedSocketServicer)) {
					continue; // not a connection
				}
				AcceptedSocketServicer<?> connection = (AcceptedSocketServicer<?>) attachment;
				if (connection.isTerminated || (connection.head != null)) {
					continue; // terminated, or request being serviced
				}
				if ((this.currentTime - connection.lastActivityTime) >= this.idleTimeout) {
					if (idleKeys == null) {
						idleKeys = new ArrayList<>();
					}
					idleKeys.add(key);
				}
			}

			// Close the idle connections
			if (idleKeys != null) {
				for (SelectionKey idleKey : idleKeys) {
					LOGGER.log(Level.FINE, "Closing idle connection");
					SocketManager.terminteSelectionKey(false, idleKey, this, null);
				}
			}
		}

		/**
		 * Indicates if the current {@link Thread} is the {@link SocketListener}
		 * {@link Thread}.
		 * 
		 * @return <code>true</code> if current {@link Thread} is {@link SocketListener}
		 *         {@link Thread}.
		 */
		private final boolean isSocketListenerThread() {
			SocketListener threadSafeSocketListener = threadSocketLister.get();
			return (this == threadSafeSocketListener);
		}

		/**
		 * Ensures execution by {@link SocketListener} {@link Thread}.
		 * 
		 * @throws IllegalStateException If different {@link Thread}.
		 */
		private final void ensureSocketListenerThread() throws IllegalStateException {

			// Ensure only handle requests on socket listener thread
			if (!this.isSocketListenerThread()) {
				throw new IllegalStateException(
						"Attempting to handle request via alternate thread " + Thread.currentThread().getName());
			}
		}

		/**
		 * Shuts down this {@link SocketListener}.
		 * 
		 * @throws IOException If fails to notify of shutdown.
		 */
		private final void shutdown() throws IOException {
			try {
				// Send message to shutdown
				this.shutdownPipe.sink().write(NOTIFY_BUFFER.duplicate());
			} catch (IOException ex) {
				// Determine if already shutdown
				if ("Broken pipe".equals(ex.getMessage())) {
					return;
				}

				// Other failure, so propagate
				throw ex;
			}
		}

		/*
		 * =================== Runnable =========================
		 */

		@Override
		public final void run() {

			// Register this socket listener with the thread
			threadSocketLister.set(this);

			try {
				// Loop until shutdown
				while (!this.isShutdown) {

					// Select keys
					try {
						this.selector.select(50);
					} catch (IOException ex) {
						// Should not occur
						LOGGER.log(Level.SEVERE, "Selector failure", ex);
						return; // fatal error, so can not continue
					}

					// Close the idle connections
					// (only need check when the time changes)
					if (this.idleTimeout > 0) {
						long time = this.clock.getTime();
						if (time != this.currentTime) {
							this.currentTime = time;
							this.closeIdleConnections();
						}
					}

					// Obtain the selected keys
					Set<SelectionKey> selectedKeys = this.selector.selectedKeys();

					// Service the selected keys
					Iterator<SelectionKey> iterator = selectedKeys.iterator();
					NEXT_KEY: while (iterator.hasNext()) {
						SelectionKey selectedKey = iterator.next();
						iterator.remove();

						try {

							// Obtain ready operations
							int readyOps = selectedKey.readyOps();

							// Determine if accept
							if ((readyOps & SelectionKey.OP_ACCEPT) == SelectionKey.OP_ACCEPT) {

								// Obtain the accept handler
								@SuppressWarnings("unchecked")
								AcceptHandler<Object> handler = (AcceptHandler<Object>) selectedKey.attachment();

								try {
									// Accept the connection
									SocketChannel socketChannel = handler.channel.accept();

									// Flag socket as unblocking
									socketChannel.configureBlocking(false);

									// Configure the socket
									Socket socket = socketChannel.socket();
									socket.setTcpNoDelay(true);
									socket.setReceiveBufferSize(this.socketReceiveBufferSize);
									socket.setSendBufferSize(this.socketSendBufferSize);
									handler.acceptedSocketDecorator.decorate(socket);

									// Manage the accepted socket
									AcceptedSocket<Object> acceptedSocket = new AcceptedSocket<>(handler,
											socketChannel);
									SocketManager.this.manageAcceptedSocket(acceptedSocket);

								} catch (IOException ex) {
									// Should not fail to accept connection
									LOGGER.log(Level.WARNING, "Failed to accept socket connection", ex);
								}

								// Accepted the connection
								continue NEXT_KEY;
							}

							// Determine if read content
							if ((readyOps & SelectionKey.OP_READ) == SelectionKey.OP_READ) {

								// Obtain the read handler
								AbstractReadHandler handler = (AbstractReadHandler) selectedKey.attachment();

								// Drain the socket of data
								int readsOnSelect = 0;
								ByteBuffer buffer;
								do {

									// Prepare for reading
									handler.prepareForRead();

									// Ensure have buffer to handle read
									// Need to track if new (as pool buffers)
									boolean isNewBuffer;
									if ((handler.readBuffer == null)
											|| (handler.readBuffer.pooledBuffer.remaining() == 0)) {
										// Require a new buffer
										handler.readBuffer = this.bufferPool.getPooledStreamBuffer();
										buffer = handler.readBuffer.pooledBuffer;
										isNewBuffer = true;
									} else {
										/*
										 * Tests are finding that re-using the buffer with position != 0 causes invalid
										 * data. To overcome this, need to create duplicate with position 0. Note that
										 * for direct buffers slicing takes a new memory location (likely why has
										 * issue).
										 */
										buffer = handler.readBuffer.pooledBuffer.slice();
										isNewBuffer = false;
									}

									// Read content from channel
									int bytesRead = handler.channel.read(buffer);
									readsOnSelect++;

									// Determine if closed connection
									if (bytesRead < 0) {
										// Connection closed, so terminate
										SocketManager.terminteSelectionKey(false, selectedKey, this, null);
										continue NEXT_KEY;
									}

									// Must update position (if re-use buffer)
									if (!isNewBuffer) {
										BufferJvmFix.position(handler.readBuffer.pooledBuffer,
												BufferJvmFix.position(handler.readBuffer.pooledBuffer) + bytesRead);
									}

									// Handle the read
									handler.handleRead(bytesRead, isNewBuffer);

								} while ((buffer.remaining() == 0) && (readsOnSelect < this.maxReadsOnSelect)
										&& handler.isContinueReading());
							}

							// Determine if write content
							if ((readyOps & SelectionKey.OP_WRITE) == SelectionKey.OP_WRITE) {

								// Write further data to the socket
								AcceptedSocketServicer<?> acceptedSocket = (AcceptedSocketServicer<?>) selectedKey
										.attachment();
								if (acceptedSocket.unsafeSendWrites()) {
									// Content written, no longer write interest
									acceptedSocket.writeOps = 0;
									selectedKey.interestOps(acceptedSocket.readOps() | acceptedSocket.writeOps);

									// May now have sent all responses
									acceptedSocket.unsafeShutdownOutputOnceResponded();

									// Responses written, so may resume servicing requests
									acceptedSocket.unsafeResumeServicing();
								}
							}

						} catch (Throwable ex) {
							SocketManager.terminteSelectionKey(false, selectedKey, this, ex);
							continue NEXT_KEY;
						}
					}
				}

			} finally {

				// Clear socket listener from the thread
				threadSocketLister.set(null);

				try {
					// Release buffers kept for requests of terminated connections
					for (AcceptedSocketServicer<?> connection : new ArrayList<>(
							this.terminatedServicingConnections)) {
						connection.terminate(true);
					}

					// Release the handler buffers
					this.acceptSocketHandler.releaseStreamBuffers();
					this.socketRunnableHandler.releaseStreamBuffers();
					this.safeWriteSocketHandler.releaseStreamBuffers();
					this.bulkFlushWritesHandler.releaseStreamBuffers();
					this.safeCloseConnectionHandler.releaseStreamBuffers();
					this.shutdownHandler.releaseStreamBuffers();

				} finally {
					try {
						// Shutting down, so close selector
						this.selector.close();
					} catch (IOException ex) {
						LOGGER.log(Level.WARNING, "Failed to close selector", ex);
					}
				}
			}
		}
	}

	/**
	 * Accept handler.
	 */
	private static class AcceptHandler<R> {

		/**
		 * {@link ServerSocketChannel}.
		 */
		private final ServerSocketChannel channel;

		/**
		 * {@link AcceptedSocketDecorator}.
		 */
		private final AcceptedSocketDecorator acceptedSocketDecorator;

		/**
		 * {@link SocketServicerFactory}.
		 */
		private final SocketServicerFactory<R> socketServicerFactory;

		/**
		 * {@link RequestServicerFactory}.
		 */
		private final RequestServicerFactory<R> requestServicerFactory;

		/**
		 * Instantiate.
		 * 
		 * @param channel                 {@link ServerSocketChannel}.
		 * @param acceptedSocketDecorator {@link AcceptedSocketDecorator}.
		 * @param socketServicerFactory   {@link SocketServicer}.
		 * @param requestServicerFactory  {@link RequestServicer}.
		 */
		private AcceptHandler(ServerSocketChannel channel, AcceptedSocketDecorator acceptedSocketDecorator,
				SocketServicerFactory<R> socketServicerFactory, RequestServicerFactory<R> requestServicerFactory) {
			this.channel = channel;
			this.acceptedSocketDecorator = acceptedSocketDecorator;
			this.socketServicerFactory = socketServicerFactory;
			this.requestServicerFactory = requestServicerFactory;
		}
	}

	/**
	 * Abstract functionality for handling reads.
	 */
	private static abstract class AbstractReadHandler {

		/**
		 * {@link ReadableByteChannel}.
		 */
		private final ReadableByteChannel channel;

		/**
		 * Current {@link StreamBuffer} for read content.
		 */
		protected StreamBuffer<ByteBuffer> readBuffer = null;

		/**
		 * Instantiate.
		 * 
		 * @param channel {@link ReadableByteChannel}.
		 */
		public AbstractReadHandler(ReadableByteChannel channel) {
			this.channel = channel;
		}

		/**
		 * Prepares for reading.
		 */
		public abstract void prepareForRead();

		/**
		 * Handles the read.
		 * 
		 * @param bytesRead   Number of bytes read.
		 * @param isNewBuffer Indicates if new {@link StreamBuffer}.
		 * @throws Throwable If fails to handle read.
		 */
		public abstract void handleRead(long bytesRead, boolean isNewBuffer) throws Throwable;

		/**
		 * Indicates whether to continue reading further data, after handling a read.
		 * 
		 * @return <code>true</code> to continue reading further data.
		 */
		public boolean isContinueReading() {
			return true;
		}

		/**
		 * Releases the {@link StreamBuffer} instances used by this
		 * {@link AbstractReadHandler}.
		 */
		public void releaseStreamBuffers() {
			if (this.readBuffer != null) {
				this.readBuffer.release();
				this.readBuffer = null;
			}
		}
	}

	/**
	 * Safe {@link AbstractReadHandler}.
	 */
	private static abstract class AbstractSafeReadHandler<E> extends AbstractReadHandler {

		/**
		 * {@link Pipe} to send unsafe operations.
		 */
		private final Pipe pipe;

		/**
		 * Unsafe events to be run in safe context.
		 */
		private final List<E> events = new ArrayList<>();

		/**
		 * Indicates if notified.
		 */
		private boolean isNotified = false;

		/**
		 * Instantiate.
		 * 
		 * @param pipe       {@link Pipe} to send unsafe events to be handled safely.
		 * @param readBuffer {@link StreamBuffer} to read notifications.
		 */
		public AbstractSafeReadHandler(Pipe pipe, StreamBuffer<ByteBuffer> readBuffer) {
			super(pipe.source());
			this.pipe = pipe;
			this.readBuffer = readBuffer;
		}

		/**
		 * Sends the unsafe event to be handled safely.
		 * 
		 * @param event Unsafe event.
		 */
		protected synchronized final void sendUnsafeEvent(E event) {

			// Queue the event
			this.events.add(event);

			// Notify queue accepted sockets
			if (!this.isNotified) {
				try {
					this.pipe.sink().write(NOTIFY_BUFFER.duplicate());
					this.isNotified = true;
				} catch (IOException ex) {
					// Error on pipe means shutting down
					// Shutdown will close connections
					LOGGER.log(Level.FINEST,
							"Failed to send unsafe event " + event + " [" + event.getClass().getName() + "]", ex);
				}
			}
		}

		/**
		 * Safely handles the event.
		 * 
		 * @param event Event.
		 */
		protected abstract void safelyHandleEvent(E event);

		/*
		 * ============== AbstractReadHandler ================
		 */

		@Override
		public void prepareForRead() {
			// Clear the read buffer (as just notification)
			this.readBuffer.pooledBuffer.clear();
		}

		@Override
		@SuppressWarnings("unchecked")
		public final void handleRead(long bytesRead, boolean isNewBuffer) throws Throwable {

			// Obtain copy of events (reduces time for lock contention)
			E[] safeEvents;
			synchronized (this) {

				// No longer notified (repeatable, so ensure unset)
				this.isNotified = false;

				// Copy the events
				safeEvents = (E[]) this.events.toArray();

				// Events will be handled
				this.events.clear();
			}

			// Safely handle the events
			for (int i = 0; i < safeEvents.length; i++) {
				try {
					this.safelyHandleEvent(safeEvents[i]);
				} catch (Throwable ex) {
					// Must handle the remaining events (they are for other connections)
					LOGGER.log(Level.WARNING, "Failure handling " + this.getClass().getSimpleName() + " event", ex);
				}
			}
		}
	}

	/**
	 * Accept {@link Socket} handler.
	 */
	private static class AcceptSocketHandler extends AbstractSafeReadHandler<AcceptedSocket<?>> {

		/**
		 * {@link SocketListener}.
		 */
		private final SocketListener socketListener;

		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocketPipe {@link AcceptedSocketServicer} {@link Pipe}.
		 * @param listener           {@link SocketListener}.
		 * @param readBuffer         {@link StreamBuffer} to read notifications.
		 */
		private AcceptSocketHandler(Pipe acceptedSocketPipe, SocketListener listener,
				StreamBuffer<ByteBuffer> readBuffer) {
			super(acceptedSocketPipe, readBuffer);
			this.socketListener = listener;
		}

		/**
		 * Services an {@link AcceptedSocketServicer}.
		 * 
		 * @param accceptedSocket {@link AcceptedSocketServicer}.
		 * @throws IOException If fails to service the {@link AcceptedSocketServicer}.
		 */
		private final <R> void serviceAcceptedSocket(AcceptedSocket<R> accceptedSocket) {
			this.sendUnsafeEvent(accceptedSocket);
		}

		/*
		 * ============== AbstractReadHandler ================
		 */

		@Override
		@SuppressWarnings({ "rawtypes", "unchecked" })
		protected void safelyHandleEvent(AcceptedSocket<?> acceptedSocket) {

			// Accept the socket (registers itself for servicing)
			try {
				new AcceptedSocketServicer(acceptedSocket, this.socketListener);
			} catch (Throwable ex) {
				LOGGER.log(Level.WARNING, "Failed to register accepted socket", ex);
			}
		}
	}

	/**
	 * Accepted {@link Socket}.
	 */
	private static class AcceptedSocket<R> {

		/**
		 * {@link AcceptHandler}.
		 */
		private final AcceptHandler<R> acceptHandler;

		/**
		 * {@link SocketChannel} for the accepted {@link Socket}.
		 */
		protected final SocketChannel socketChannel;

		/**
		 * Instantiate.
		 * 
		 * @param socketChannel          {@link SocketChannel}.
		 * @param socketServicerFactory  {@link SocketServicerFactory}.
		 * @param requestServicerFactory {@link RequestServicerFactory}.
		 */
		private AcceptedSocket(AcceptHandler<R> acceptHandler, SocketChannel socketChannel) {
			this.acceptHandler = acceptHandler;
			this.socketChannel = socketChannel;
		}
	}

	/**
	 * Accepted {@link Socket} servicer.
	 */
	private static class AcceptedSocketServicer<R> extends AbstractReadHandler implements RequestHandler<R> {

		/**
		 * {@link SocketChannel}.
		 */
		private final SocketChannel socketChannel;

		/**
		 * {@link SocketServicer}.
		 */
		private final SocketServicer<R> socketServicer;

		/**
		 * {@link RequestServicer}.
		 */
		private final RequestServicer<R> requestServicer;

		/**
		 * {@link SocketListener}.
		 */
		private final SocketListener socketListener;

		/**
		 * {@link SelectionKey}.
		 */
		private final SelectionKey selectionKey;

		/**
		 * Indicates if within an active read, so that a flush will be triggered at the
		 * end. If not going to flush, then must flush on send. This is typically
		 * because another {@link Thread} has triggered the write.
		 */
		private boolean isGoingToFlush = false;

		/**
		 * Last compacted response {@link StreamBuffer} counted in the
		 * {@link #compactedResponseBufferCount}. <code>null</code> if none counted.
		 */
		private StreamBuffer<ByteBuffer> compactedResponseCountedTail = null;

		/**
		 * Number of compacted response {@link StreamBuffer} instances, up to and
		 * including the {@link #compactedResponseCountedTail}.
		 */
		private int compactedResponseBufferCount = 0;

		/**
		 * Indicates if servicing data via the {@link SocketServicer}. While servicing,
		 * the {@link SocketServicer} determines itself whether to continue handling
		 * requests (so is not to be resumed).
		 */
		private boolean isServicing = false;

		/**
		 * Indicates if reading has been halted, due to too many active requests or the
		 * client not reading the responses. The {@link SocketServicer} may then have
		 * data it is yet to service, so is to be resumed once reading again.
		 */
		private boolean isReadHalted = false;

		/**
		 * Filled request {@link StreamBuffer} instances to be released with the next
		 * {@link SocketRequest}. See {@link SocketRequest#headRequestBuffer}.
		 */
		private StreamBuffer<ByteBuffer> releaseRequestBuffers = null;

		/**
		 * Previous request {@link StreamBuffer}.
		 */
		private StreamBuffer<ByteBuffer> previousRequestBuffer = null;

		/**
		 * Head {@link SocketRequest}.
		 */
		private SocketRequest<R> head = null;

		/**
		 * Tail {@link SocketRequest}.
		 */
		private SocketRequest<R> tail = null;

		/**
		 * Number of active {@link SocketRequest} instances.
		 */
		private int activeSocketRequests = 0;

		/**
		 * To avoid TCP overheads, response {@link StreamBuffer} instances are compacted
		 * into a new single {@link StreamBuffer} linked list to fill {@link Socket}
		 * buffers. This allows disabling Nagle's algorithm.
		 */
		private StreamBuffer<ByteBuffer> compactedResponseHead = null;

		/**
		 * Head {@link StreamBuffer} to the linked list of {@link StreamBuffer}
		 * instances for writing to the {@link Socket}.
		 */
		private StreamBuffer<ByteBuffer> writeResponseHead = null;

		/**
		 * Initially nothing to write.
		 */
		private int writeOps = 0;

		/**
		 * Indicates if the connection has been terminated. No further data is read nor
		 * written.
		 */
		private boolean isTerminated = false;

		/**
		 * Indicates if closing the connection once the responses have been sent for the
		 * requests already handled. No further requests are handled, with further data
		 * from the client being discarded.
		 */
		private boolean isCloseAfterResponses = false;

		/**
		 * Indicates if the output of the {@link SocketChannel} is shut down. This is
		 * after sending all the responses when closing after responses.
		 */
		private boolean isOutputShutdown = false;

		/**
		 * Time of the last activity on the connection. Activity is receiving data
		 * from the client, sending data to the client and a request writing its
		 * response. Only maintained if closing idle connections.
		 */
		private long lastActivityTime;


		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocket {@link AcceptedSocket}.
		 * @param socketListener {@link SocketListener} servicing the
		 *                       {@link AcceptedSocket}.
		 * @throws IOException If fails to set up servicing the {@link AcceptedSocket}.
		 */
		private AcceptedSocketServicer(AcceptedSocket<R> acceptedSocket, SocketListener socketListener)
				throws IOException {
			super(acceptedSocket.socketChannel);
			this.socketChannel = acceptedSocket.socketChannel;
			this.socketListener = socketListener;
			this.lastActivityTime = socketListener.currentTime;

			// Create the socket servicer
			this.socketServicer = acceptedSocket.acceptHandler.socketServicerFactory.createSocketServicer(this);

			// Create the request servicer
			this.requestServicer = acceptedSocket.acceptHandler.requestServicerFactory
					.createRequestServicer(this.socketServicer);

			// Register for servicing
			this.selectionKey = acceptedSocket.socketChannel.register(this.socketListener.selector,
					SelectionKey.OP_READ, this);
		}

		/**
		 * Obtains the read ops.
		 * 
		 * @return Read ops.
		 */
		private int readOps() {

			// Always read if closing after responses.
			// (Data is discarded, so no further requests. Reading detects the client
			// closing the connection.)
			if (this.isCloseAfterResponses) {
				return SelectionKey.OP_READ;
			}

			// Do not read while waiting on the client to read the responses.
			// (The socket is full, so responses to further requests would queue in
			// memory. Reading resumes once the queued responses are written.)
			if (this.writeOps != 0) {
				this.isReadHalted = true;
				return 0;
			}

			// Read only if not too many active requests
			if (this.activeSocketRequests >= this.socketListener.maxActiveSocketRequests) {
				this.isReadHalted = true;
				return 0;
			}
			return SelectionKey.OP_READ;
		}

		/**
		 * Undertakes executing the {@link SocketRunnable}.
		 * 
		 * @param runnable {@link SocketRunnable}.
		 */
		private final void unsafeExecute(SocketRunnable runnable) {
			try {
				runnable.run();
			} catch (Throwable ex) {
				this.unsafeCloseConnection(ex);
			}
		}

		/**
		 * {@link Thread} unsafe Writes the response.
		 * 
		 * @param socketRequest        {@link SocketRequest}.
		 * @param responseHeaderWriter {@link ResponseHeaderWriter}.
		 * @param headResponseBuffer   Head response {@link StreamBuffer} of the linked
		 *                             list of {@link StreamBuffer} instances for the
		 *                             {@link SocketRequest}.
		 */
		private final void unsafeWriteResponse(SocketRequest<R> socketRequest,
				ResponseHeaderWriter responseHeaderWriter, StreamBuffer<ByteBuffer> headResponseBuffer) {

			// Request is no longer using its request buffers
			socketRequest.isResponseWritten = true;

			// Request has written its response
			this.lastActivityTime = this.socketListener.currentTime;

			// Determine if connection terminated
			if (this.isTerminated) {

				// No connection, so discard the response
				StreamBufferUtil.releaseUnwritten(headResponseBuffer);

				// Request buffers were kept for the requests still being serviced.
				// Therefore, release them once all the requests have responded.
				if (!this.isRequestBeingServiced()) {
					this.releaseRequestStreamBuffers();
				}
				return;
			}

			// Provide the response for the request
			socketRequest.responseHeaderWriter = responseHeaderWriter;
			socketRequest.headResponseBuffer = headResponseBuffer;

			// Request buffers are not released here, as they may also contain the
			// bytes of earlier pipelined requests that are yet to write a response.
			// They are released below once all earlier requests have responded.

			// Prepare the pooled response buffers
			StreamBuffer<ByteBuffer> prepareBuffer = headResponseBuffer;
			while (prepareBuffer != null) {
				if (prepareBuffer.pooledBuffer != null) {
					BufferJvmFix.flip(prepareBuffer.pooledBuffer);
				}
				prepareBuffer = prepareBuffer.next;
			}

			try {

				// Ensure have a compact response head
				if (this.compactedResponseHead == null) {
					this.compactedResponseHead = this.socketListener.bufferPool.getPooledStreamBuffer();
				}

				// Obtain the unfilled write buffer
				StreamBuffer<ByteBuffer> writeBuffer = this.compactedResponseHead;
				while (writeBuffer.next != null) {
					writeBuffer = writeBuffer.next;
				}

				// Compact the stream buffers for writing
				while (this.head != null) {

					// Ensure a response for request
					if ((this.head.responseHeaderWriter == null) && (this.head.headResponseBuffer == null)) {
						// No response yet.
						// Must still flush the responses compacted for the earlier requests.
						break;
					}

					// Ensure have space to write content
					if ((writeBuffer.pooledBuffer == null) || (writeBuffer.pooledBuffer.remaining() == 0)) {
						// Require new write buffer
						writeBuffer.next = this.socketListener.bufferPool.getPooledStreamBuffer();
						writeBuffer = writeBuffer.next;
					}

					// Determine if write the header
					if (this.head.responseHeaderWriter != null) {

						// Write the header
						this.head.responseHeaderWriter.write(writeBuffer, this.socketListener.bufferPool);

						// Clear writer (so only writes once)
						this.head.responseHeaderWriter = null;
					}

					// Obtain the unfilled write buffer
					// (may not be writer buffer after header written)
					while (writeBuffer.next != null) {
						writeBuffer = writeBuffer.next;
					}

					// Compact the content
					while (this.head.headResponseBuffer != null) {

						// Obtain the next buffer
						StreamBuffer<ByteBuffer> streamBuffer = this.head.headResponseBuffer;
						boolean isReleaseStreamBuffer;
						if (streamBuffer.fileBuffer != null) {
							// Append the file buffer
							// (avoids copying data into user space for DMA)
							writeBuffer.next = streamBuffer;
							isReleaseStreamBuffer = false;
							writeBuffer = writeBuffer.next;

						} else {
							// Pooled / Unpooled buffer
							ByteBuffer buffer = (streamBuffer.pooledBuffer != null) ? streamBuffer.pooledBuffer
									: streamBuffer.unpooledByteBuffer;
							isReleaseStreamBuffer = true;

							// Ensure have pooled buffer for writing
							if (writeBuffer.pooledBuffer == null) {
								writeBuffer.next = this.socketListener.bufferPool.getPooledStreamBuffer();
								writeBuffer = writeBuffer.next;
							}

							// Compact the data into the write buffer
							int writeBufferRemaining = writeBuffer.pooledBuffer.remaining();
							int bytesToWrite = buffer.remaining();
							if (writeBufferRemaining >= bytesToWrite) {
								// Space available to write the entire buffer
								writeBuffer.pooledBuffer.put(buffer);

							} else {
								// Must slice up buffer to write
								ByteBuffer slice = buffer.duplicate();
								int slicePosition = BufferJvmFix.position(slice);
								do {
									// Write the slice
									BufferJvmFix.limit(slice, slicePosition + writeBufferRemaining);
									writeBuffer.pooledBuffer.put(slice);

									// Decrement bytes to write
									slicePosition += writeBufferRemaining;
									bytesToWrite -= writeBufferRemaining;

									// Setup for next write
									writeBuffer.next = this.socketListener.bufferPool.getPooledStreamBuffer();
									writeBuffer = writeBuffer.next;

									// Setup slice for next write
									writeBufferRemaining = Math.min(writeBuffer.pooledBuffer.remaining(), bytesToWrite);
									BufferJvmFix.position(slice, slicePosition);

								} while (bytesToWrite > 0);
							}
						}

						// Buffer compacted, move next (releasing written)
						this.head.headResponseBuffer = streamBuffer.next;

						// Must release buffer (after released from chain)
						if (isReleaseStreamBuffer) {
							streamBuffer.release();
						}
					}

					// Head request and all requests before it have now responded.
					// Therefore, no request is using the head's request buffers.
					while (this.head.headRequestBuffer != null) {
						StreamBuffer<ByteBuffer> release = this.head.headRequestBuffer;
						this.head.headRequestBuffer = this.head.headRequestBuffer.next;

						// Must release buffer after released from chain
						release.release();
					}

					// Compacted head response, so move onto next request
					this.head = this.head.next;

					// Determine if start reading again
					this.activeSocketRequests--;
					if (this.activeSocketRequests == (this.socketListener.maxActiveSocketRequests - 1)) {

						// Gone just below threshold, so may read again
						// (unless waiting on the client to read the responses)
						if (this.isServicing) {
							// Servicing data, so the servicer continues handling requests.
							// (Should it have stopped, it is resumed at the end of servicing)
							this.selectionKey.interestOps(this.writeOps | this.readOps());

						} else {
							// The servicer may have data it is yet to service. It must service this
							// before being provided further data. Therefore, resume the servicer
							// before reading again. Must not resume from here, as part way through
							// the responses. Therefore, resume from the socket listener.
							this.socketListener.socketRunnableHandler.safeExecute(this,
									() -> this.unsafeResumeServicing());
						}
					}
				}

				// If not going to flush, must flush immediately
				if (!this.isGoingToFlush) {
					// Flush the writes in the future
					// (allows multiple writes to be flush on same packets)
					this.socketListener.bulkFlushWritesHandler.bulkFlushWrites(this);

				} else {
					// Count the buffers of responses to be written at the end of the read
					// (only counting the buffers added, since last counted)
					StreamBuffer<ByteBuffer> countBuffer = this.compactedResponseCountedTail;
					if (countBuffer == null) {
						countBuffer = this.compactedResponseHead;
						this.compactedResponseBufferCount = 1;
					}
					while (countBuffer.next != null) {
						countBuffer = countBuffer.next;
						this.compactedResponseBufferCount++;
					}
					this.compactedResponseCountedTail = countBuffer;

					// Determine the number of buffers that fills the socket
					if (this.socketListener.socketSendBufferCount == 0) {
						this.socketListener.socketSendBufferCount = Math.max(1, this.socketListener.socketSendBufferSize
								/ this.compactedResponseHead.pooledBuffer.capacity());
					}

					// Once more responses than the socket can take, write now rather than at
					// the end of the read. This finds whether the client is reading the
					// responses. If not, no further requests are serviced from the data
					// already read.
					if (this.compactedResponseBufferCount > this.socketListener.socketSendBufferCount) {
						try {
							this.unsafeFlushWrites();
						} catch (IOException ex) {
							this.unsafeCloseConnection(ex);
						}
					}
				}

			} catch (CancelledKeyException ex) {
				// Connection cancelled, so ensure cleaned up
				terminteSelectionKey(false, this.selectionKey, this.socketListener, ex);
			}
		}

		/**
		 * Undertakes flushing the response data to the {@link SocketChannel}.
		 */
		private final void unsafeFlushWrites() throws IOException {

			// Do nothing if no compact responses to flush
			if (this.compactedResponseHead == null) {
				// May already have sent all responses
				this.unsafeShutdownOutputOnceResponded();
				return;
			}

			// Capture head for sending
			StreamBuffer<ByteBuffer> response = this.compactedResponseHead;
			this.compactedResponseCountedTail = null;
			this.compactedResponseBufferCount = 0;

			// Prepare compacted buffers for writing
			while (this.compactedResponseHead != null) {
				if (this.compactedResponseHead.pooledBuffer != null) {
					BufferJvmFix.flip(this.compactedResponseHead.pooledBuffer);
				}
				this.compactedResponseHead = this.compactedResponseHead.next;
			}
			// compact response head should now be null

			// Append response for writing
			this.unsafeAppendWrite(response);

			// Send the data
			this.unsafeSendWrites();

			// May now have sent all responses
			this.unsafeShutdownOutputOnceResponded();
		}

		/**
		 * <p>
		 * Shuts down the output of the {@link SocketChannel}, if closing the connection
		 * after responses and all the responses have been sent.
		 * <p>
		 * This notifies the client there are no further responses. The connection is
		 * then terminated on the client closing its side.
		 */
		private final void unsafeShutdownOutputOnceResponded() {

			// Only invoked by Socket Listener thread

			// Determine if closing after responses
			if ((!this.isCloseAfterResponses) || this.isOutputShutdown || this.isTerminated) {
				return;
			}

			// Determine if still responses to send
			if ((this.head != null) || (this.compactedResponseHead != null) || (this.writeResponseHead != null)) {
				return;
			}

			// All responses sent, so no further output
			this.isOutputShutdown = true;
			try {
				this.socketChannel.shutdownOutput();
			} catch (IOException ex) {
				// Connection failed, so terminate
				this.unsafeCloseConnection(ex);
			}
		}

		/**
		 * Undertakes appending {@link StreamBuffer} instances for writing to the
		 * {@link SocketChannel}.
		 * 
		 * @param writeHead Head {@link StreamBuffer} to linked list of
		 *                  {@link StreamBuffer} instances to write to the
		 *                  {@link SocketChannel}.
		 */
		private final void unsafeAppendWrite(StreamBuffer<ByteBuffer> writeHead) {

			// Obtain the tail write buffer
			StreamBuffer<ByteBuffer> tailWriteBuffer = this.writeResponseHead;
			if (tailWriteBuffer != null) {
				while (tailWriteBuffer.next != null) {
					tailWriteBuffer = tailWriteBuffer.next;
				}
			}

			// Join the send buffers for writing
			if (tailWriteBuffer == null) {
				this.writeResponseHead = writeHead;
			} else {
				tailWriteBuffer.next = writeHead;
			}
		}

		/**
		 * Undertakes sending the response data.
		 * 
		 * @return <code>true</code> if all response data written. Otherwise,
		 *         <code>false</code> indicating the {@link Socket} buffer filled.
		 */
		private final boolean unsafeSendWrites() throws IOException {

			// Flush the compacted buffers to the socket
			while (this.writeResponseHead != null) {

				// Determine if file buffer
				if (this.writeResponseHead.fileBuffer != null) {
					// Write the file content to the socket
					FileBuffer writeBuffer = this.writeResponseHead.fileBuffer;

					// Determine the position and count
					long position = writeBuffer.position + writeBuffer.bytesWritten;
					long count = (writeBuffer.count < 0 ? writeBuffer.file.size() - writeBuffer.position
							: writeBuffer.count) - writeBuffer.bytesWritten;

					// Write the file content to the socket
					long bytesWritten = writeBuffer.file.transferTo(position, count, this.socketChannel);
					if (bytesWritten > 0) {
						// Sent data to the client
						this.lastActivityTime = this.socketListener.currentTime;
					}

					// Increment the number of bytes written
					writeBuffer.bytesWritten += bytesWritten;

					// Determine if written all bytes
					if (bytesWritten < count) {
						// Not all bytes written, so write when emptied

						// Flag interest in write (as buffer full)
						this.writeOps = SelectionKey.OP_WRITE;
						this.selectionKey.interestOps(this.readOps() | this.writeOps);

						// Can not write anything further
						return false; // require further writes
					}

				} else {
					// Pooled / Unpooled buffer
					ByteBuffer writeBuffer = (this.writeResponseHead.pooledBuffer != null)
							? this.writeResponseHead.pooledBuffer
							: this.writeResponseHead.unpooledByteBuffer;

					// Write the buffer to the socket
					if (this.socketChannel.write(writeBuffer) > 0) {
						// Sent data to the client
						this.lastActivityTime = this.socketListener.currentTime;
					}

					// Determine if written all bytes
					if (writeBuffer.remaining() != 0) {
						// Not all bytes written, so write when buffer emptied

						// Flag interest in write (as buffer full)
						this.writeOps = SelectionKey.OP_WRITE;
						this.selectionKey.interestOps(this.readOps() | this.writeOps);

						// Can not write anything further
						return false; // require further writes
					}
				}

				// Capture buffer for release, and move to next buffer
				StreamBuffer<ByteBuffer> release = this.writeResponseHead;
				this.writeResponseHead = this.writeResponseHead.next;

				// Release the written buffer
				release.release();

				// Notify file written
				// (after moving to next buffer, so is only ever notified the once)
				if ((release.fileBuffer != null) && (release.fileBuffer.callback != null)) {
					release.fileBuffer.callback.complete(release.fileBuffer.file, true);
				}
			}

			// As here, all data written
			return true;
		}

		/**
		 * Closes the connection.
		 * 
		 * @param exception Possible {@link Throwable} being the cause of the close of
		 *                  the connection. <code>null</code> if normal close.
		 */
		private final void unsafeCloseConnection(Throwable exception) {
			SocketManager.terminteSelectionKey(false, this.selectionKey, this.socketListener, exception);
		}

		/*
		 * ============== AbstractReadHandler ================
		 */

		@Override
		public void prepareForRead() {
			// Do nothing, as continue reading into existing buffer
		}

		@Override
		public final void handleRead(long bytesRead, boolean isNewBuffer) throws IOException {

			// Only invoked by Socket Listener thread

			// Discard the data if closing after responses.
			// (Discarded data is not activity, so the connection closes on being idle
			// should the client not close it)
			if (this.isCloseAfterResponses) {
				// Read buffer contains no request data, so re-use for next read
				BufferJvmFix.clear(this.readBuffer.pooledBuffer);
				return;
			}

			// Received data from the client
			this.lastActivityTime = this.socketListener.currentTime;

			// Going to flush at end of read
			this.isGoingToFlush = true;

			// Keep track of buffers (to enable releasing)
			if (isNewBuffer && (this.previousRequestBuffer != null)) {
				// New buffer (release previous on servicing request)
				this.previousRequestBuffer.next = this.releaseRequestBuffers;
				this.releaseRequestBuffers = this.previousRequestBuffer;
			}
			this.previousRequestBuffer = this.readBuffer;

			// Service the socket (if have bytes)
			this.isServicing = true;
			try {
				this.socketServicer.service(this.readBuffer, bytesRead, isNewBuffer);
			} finally {
				this.isServicing = false;
			}

			// Ensure flush writes
			this.isGoingToFlush = false;
			this.unsafeFlushWrites();

			// Reading may have been halted then allowed again while servicing.
			// Ensure the servicer has serviced all its data before reading further data.
			this.unsafeResumeServicing();
		}

		@Override
		public boolean isContinueReading() {
			// Stop reading if halted (or terminated)
			return (!this.isTerminated)
					&& (this.isCloseAfterResponses || ((!this.isReadHalted) && (this.readOps() != 0)));
		}

		/**
		 * <p>
		 * Resumes servicing the data already read, if reading was halted and is no
		 * longer halted.
		 * <p>
		 * Must only be invoked directly by the {@link SocketListener} (never from
		 * within servicing nor writing a response).
		 */
		private final void unsafeResumeServicing() throws IOException {

			// Only invoked by Socket Listener thread

			// Resume until all data serviced (or again halted)
			while (this.isReadHalted) {

				// Nothing to resume if no further requests
				if (this.isTerminated || this.isCloseAfterResponses) {
					return;
				}

				// Determine if still halted
				int readOps = this.readOps();
				if (readOps == 0) {
					return;
				}

				// No longer halted, so read again
				this.isReadHalted = false;
				this.selectionKey.interestOps(this.writeOps | readOps);

				// Service the data already read (flushing at the end, as per a read)
				this.isGoingToFlush = true;
				this.isServicing = true;
				try {
					this.socketServicer.resume();
				} finally {
					this.isServicing = false;
				}

				// Ensure flush writes
				this.isGoingToFlush = false;
				this.unsafeFlushWrites();
			}
		}

		@Override
		public final void releaseStreamBuffers() {
			// Release all buffers
			this.terminate(true);
		}

		/**
		 * <p>
		 * Terminates the connection.
		 * <p>
		 * Cancelling a request does not stop its function that is already running. The
		 * function may continue to read the request. Therefore, while a request is
		 * still being serviced the request {@link StreamBuffer} instances are not
		 * released. Releasing them would have them re-used by another connection,
		 * with the request then reading the other connection's data. They are released
		 * once the requests being serviced have written their response.
		 * 
		 * @param isShuttingDown Indicates if shutting down. On shut down, there is no
		 *                       further use of the {@link StreamBufferPool}, so all
		 *                       {@link StreamBuffer} instances are released.
		 */
		private final void terminate(boolean isShuttingDown) {

			// Only invoked by Socket Listener thread

			// No further reading or writing
			this.isTerminated = true;

			// Release the compact buffers
			this.compactedResponseCountedTail = null;
			this.compactedResponseBufferCount = 0;
			StreamBuffer<ByteBuffer> unwrittenHead = this.compactedResponseHead;
			this.compactedResponseHead = null;
			StreamBufferUtil.releaseUnwritten(unwrittenHead);

			// Release the write buffers
			unwrittenHead = this.writeResponseHead;
			this.writeResponseHead = null;
			StreamBufferUtil.releaseUnwritten(unwrittenHead);

			// Cancel the requests (releasing their responses)
			SocketRequest<R> socketRequest = this.head;
			while (socketRequest != null) {

				// No connection (so end processing)
				if (socketRequest.processManager != null) {
					socketRequest.processManager.cancel();
					socketRequest.processManager = null;
				}

				// Release the response
				socketRequest.responseHeaderWriter = null;
				unwrittenHead = socketRequest.headResponseBuffer;
				socketRequest.headResponseBuffer = null;
				StreamBufferUtil.releaseUnwritten(unwrittenHead);

				socketRequest = socketRequest.next;
			}

			// Determine if can release the request buffers
			if (isShuttingDown || (!this.isRequestBeingServiced())) {
				// No request using the request buffers
				this.releaseRequestStreamBuffers();

			} else if (this.socketListener.terminatedServicingConnections.add(this)) {
				// Keep request buffers for requests being serviced
				this.socketServicer.terminate();
			}
		}
		/**
		 * Determines if a request is still being serviced.
		 * 
		 * @return <code>true</code> if a request is yet to write its response.
		 */
		private final boolean isRequestBeingServiced() {
			SocketRequest<R> socketRequest = this.head;
			while (socketRequest != null) {
				if (!socketRequest.isResponseWritten) {
					return true; // yet to write response
				}
				socketRequest = socketRequest.next;
			}
			return false; // all requests have written response
		}

		/**
		 * Releases the request {@link StreamBuffer} instances. Must only be invoked
		 * once no request is being serviced (or shutting down).
		 */
		private final void releaseRequestStreamBuffers() {

			// Only invoked by Socket Listener thread

			// No longer keeping request buffers.
			// Note: may be invoked again, as terminating within a read has the read
			// obtain a further buffer before finding the connection is closed.
			this.socketListener.terminatedServicingConnections.remove(this);

			// Release socket read buffer
			if (this.previousRequestBuffer != null) {
				if (this.readBuffer == this.previousRequestBuffer) {
					this.readBuffer = null; // released as previous
				}
				this.previousRequestBuffer.release();
				this.previousRequestBuffer = null;
			}
			if (this.readBuffer != null) {
				this.readBuffer.release();
				this.readBuffer = null;
			}

			// Release the request buffers
			while (this.releaseRequestBuffers != null) {
				StreamBuffer<ByteBuffer> release = this.releaseRequestBuffers;
				this.releaseRequestBuffers = this.releaseRequestBuffers.next;
				release.release();
			}

			// Release request buffers for requests
			while (this.head != null) {
				while (this.head.headRequestBuffer != null) {
					StreamBuffer<ByteBuffer> release = this.head.headRequestBuffer;
					this.head.headRequestBuffer = this.head.headRequestBuffer.next;
					release.release();
				}
				this.head = this.head.next;
			}
			this.tail = null;

			// Allow socket servicer to release buffers
			this.socketServicer.release();
		}

		/*
		 * ================ RequestHandler ===================
		 */

		@Override
		public boolean isReadingInput() {
			return (this.selectionKey.interestOps() & SelectionKey.OP_READ) == SelectionKey.OP_READ;
		}

		@Override
		public StreamBufferPool<ByteBuffer> getStreamBufferPool() {
			return this.socketListener.bufferPool;
		}

		@Override
		public final void execute(SocketRunnable runnable) {
			// Appropriately execute based on thread safety
			if (this.socketListener.isSocketListenerThread()) {
				this.unsafeExecute(runnable);

			} else {
				// Trigger to undertake execution on socket thread
				this.socketListener.socketRunnableHandler.safeExecute(this, runnable);
			}
		}

		@Override
		public final void handleRequest(R request) throws IOException {

			// Ensure only handle requests on socket listener thread
			this.socketListener.ensureSocketListenerThread();

			// Ensure no further requests if closing after responses
			if (this.isCloseAfterResponses) {
				throw new IllegalStateException(
						"No further requests may be handled, as closing connection after responses");
			}

			// Create the socket request
			SocketRequest<R> socketRequest = new SocketRequest<>(this, this.releaseRequestBuffers);
			this.releaseRequestBuffers = null;

			// Add to pipeline of requests
			if (this.head == null) {
				// First request
				this.head = socketRequest;
				this.tail = socketRequest;
			} else {
				// Append additional request
				this.tail.next = socketRequest;
				this.tail = socketRequest;
			}

			// Determine if disable read as too many active socket requests
			this.activeSocketRequests++;
			if (this.activeSocketRequests == this.socketListener.maxActiveSocketRequests) {
				this.isReadHalted = true;
				this.selectionKey.interestOps(this.writeOps);
			}

			// Service the request
			socketRequest.processManager = this.requestServicer.service(request, socketRequest);
		}

		@Override
		public final void sendImmediateData(StreamBuffer<ByteBuffer> immediateHead) {

			// Ensure only send data on socket listener thread
			this.socketListener.ensureSocketListenerThread();

			// Prepare the pooled response buffers
			StreamBuffer<ByteBuffer> streamBuffer = immediateHead;
			while (streamBuffer != null) {
				if (streamBuffer.pooledBuffer != null) {
					BufferJvmFix.flip(streamBuffer.pooledBuffer);
				}
				streamBuffer = streamBuffer.next;
			}

			// Append to write
			this.unsafeAppendWrite(immediateHead);

			// Immediately flush data
			try {
				this.unsafeSendWrites();
			} catch (IOException ex) {
				this.unsafeCloseConnection(ex);
			}
		}

		@Override
		public final void closeConnectionAfterResponses() {

			// Ensure only invoked on socket listener thread
			this.socketListener.ensureSocketListenerThread();

			// Do nothing if already closing (or closed)
			if (this.isCloseAfterResponses || this.isTerminated) {
				return;
			}
			this.isCloseAfterResponses = true;

			// Further data is discarded. However, the read buffers may contain data of
			// the requests still being serviced. Therefore, keep them until the
			// connection is terminated. Further data is read into a new buffer.
			StreamBuffer<ByteBuffer> currentReadBuffer = this.readBuffer;
			if (this.previousRequestBuffer != null) {
				if (currentReadBuffer == this.previousRequestBuffer) {
					currentReadBuffer = null; // kept as previous
				}
				this.previousRequestBuffer.next = this.releaseRequestBuffers;
				this.releaseRequestBuffers = this.previousRequestBuffer;
				this.previousRequestBuffer = null;
			}
			if (currentReadBuffer != null) {
				currentReadBuffer.next = this.releaseRequestBuffers;
				this.releaseRequestBuffers = currentReadBuffer;
			}
			this.readBuffer = null;

			try {
				// Ensure reading (to discard the data and detect the client closing)
				this.selectionKey.interestOps(this.writeOps | SelectionKey.OP_READ);

			} catch (CancelledKeyException ex) {
				// Connection cancelled, so ensure cleaned up
				terminteSelectionKey(false, this.selectionKey, this.socketListener, ex);
				return;
			}

			// Responses may already be sent
			// (if servicing a read, this is checked on flushing the writes of the read)
			if (!this.isGoingToFlush) {
				this.unsafeShutdownOutputOnceResponded();
			}
		}

		@Override
		public final void closeConnection(Throwable exception) {
			// Appropriately execute based on thread safety
			if (this.socketListener.isSocketListenerThread()) {
				this.unsafeCloseConnection(exception);

			} else {
				// Trigger to close the connection
				this.socketListener.safeCloseConnectionHandler.safeCloseConnection(this, exception);
			}
		}
	}

	/**
	 * Handles safely executing the {@link SocketRunnable}.
	 */
	private static class SocketRunnableHandler extends AbstractSafeReadHandler<AcceptedSocketRunnable> {

		/**
		 * Instantiate.
		 * 
		 * @param socketRunnablePipe Notify execution {@link Pipe}.
		 * @param readBuffer         {@link StreamBuffer} to read notifications.
		 */
		private SocketRunnableHandler(Pipe socketRunnablePipe, StreamBuffer<ByteBuffer> readBuffer) {
			super(socketRunnablePipe, readBuffer);
		}

		/**
		 * <p>
		 * Safely executes the {@link SocketRunnable}.
		 * <p>
		 * Method is synchronised to ensure data is safe across the {@link Thread}, when
		 * {@link #handleRead()} is invoked by the {@link SocketListener}
		 * {@link Thread}.
		 * 
		 * @param acceptedSocket {@link AcceptedSocketServicer}.
		 * @param runnable       {@link SocketRunnable}.
		 */
		private final <R> void safeExecute(AcceptedSocketServicer<R> acceptedSocket, SocketRunnable runnable) {
			this.sendUnsafeEvent(new AcceptedSocketRunnable(acceptedSocket, runnable));
		}

		/*
		 * ============== AbstractSafeReadHandler ================
		 */

		@Override
		protected void safelyHandleEvent(AcceptedSocketRunnable socketRunnable) {
			socketRunnable.acceptedSocket.unsafeExecute(socketRunnable.runnable);
		}
	}

	/**
	 * {@link AcceptedSocketServicer} {@link SocketRunnable}.
	 */
	private static class AcceptedSocketRunnable {

		/**
		 * {@link AcceptedSocketServicer}.
		 */
		private final AcceptedSocketServicer<?> acceptedSocket;

		/**
		 * {@link SocketRunnable}.
		 */
		private final SocketRunnable runnable;

		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocket {@link AcceptedSocketServicer}.
		 * @param runnable       {@link SocketRunnable}.
		 */
		public AcceptedSocketRunnable(AcceptedSocketServicer<?> acceptedSocket, SocketRunnable runnable) {
			this.acceptedSocket = acceptedSocket;
			this.runnable = runnable;
		}
	}

	/**
	 * Handles safely writing the {@link Socket} data (from another {@link Thread}
	 * than the {@link SocketListener} {@link Thread}).
	 */
	private static class SafeWriteSocketHandler extends AbstractSafeReadHandler<SafeWriteResponse<?>> {

		/**
		 * Instantiate.
		 * 
		 * @param writeSocketPipe Notify write {@link Pipe}.
		 * @param readBuffer      {@link StreamBuffer} to read notifications.
		 */
		private SafeWriteSocketHandler(Pipe writeSocketPipe, StreamBuffer<ByteBuffer> readBuffer) {
			super(writeSocketPipe, readBuffer);
		}

		/**
		 * <p>
		 * Safely writes the response.
		 * <p>
		 * Method is synchronised to ensure data is safe across the {@link Thread}, when
		 * {@link #handleRead()} is invoked by the {@link SocketListener}
		 * {@link Thread}.
		 * 
		 * @param acceptedSocket       {@link AcceptedSocketServicer}.
		 * @param socketRequest        {@link SocketRequest}.
		 * @param responseHeaderWriter {@link ResponseHeaderWriter}.
		 * @param headResponseBuffer   Head {@link StreamBuffer} to the linked list of
		 *                             {@link StreamBuffer} instances for the response.
		 */
		private final <R> void safeWriteResponse(AcceptedSocketServicer<R> acceptedSocket,
				SocketRequest<R> socketRequest, ResponseHeaderWriter responseHeaderWriter,
				StreamBuffer<ByteBuffer> headResponseBuffer) {
			this.sendUnsafeEvent(
					new SafeWriteResponse<>(acceptedSocket, socketRequest, responseHeaderWriter, headResponseBuffer));
		}

		/*
		 * ============== AbstractSafeReadHandler ================
		 */

		@Override
		@SuppressWarnings({ "unchecked", "rawtypes" })
		protected void safelyHandleEvent(SafeWriteResponse response) {
			try {
				response.acceptedSocket.unsafeWriteResponse(response.socketRequest, response.responseHeaderWriter,
						response.headResponseBuffer);
			} catch (Throwable ex) {
				// Failure is only for the connection of the response
				response.acceptedSocket.unsafeCloseConnection(ex);
			}
		}
	}

	/**
	 * Safe write response.
	 */
	private static class SafeWriteResponse<R> {

		/**
		 * {@link AcceptedSocketServicer}.
		 */
		private final AcceptedSocketServicer<R> acceptedSocket;

		/**
		 * {@link SocketRequest}.
		 */
		private final SocketRequest<R> socketRequest;

		/**
		 * {@link ResponseHeaderWriter}.
		 */
		private final ResponseHeaderWriter responseHeaderWriter;

		/**
		 * Head {@link StreamBuffer} to the linked list of {@link StreamBuffer}
		 * instances for the response.
		 */
		private final StreamBuffer<ByteBuffer> headResponseBuffer;

		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocket       {@link AcceptedSocketServicer}.
		 * @param socketRequest        {@link SocketRequest}.
		 * @param responseHeaderWriter {@link ResponseHeaderWriter}.
		 * @param headResponseBuffer   Head {@link StreamBuffer} to the linked list of
		 *                             {@link StreamBuffer} instances for the response.
		 */
		public SafeWriteResponse(AcceptedSocketServicer<R> acceptedSocket, SocketRequest<R> socketRequest,
				ResponseHeaderWriter responseHeaderWriter, StreamBuffer<ByteBuffer> headResponseBuffer) {
			this.acceptedSocket = acceptedSocket;
			this.socketRequest = socketRequest;
			this.responseHeaderWriter = responseHeaderWriter;
			this.headResponseBuffer = headResponseBuffer;
		}
	}

	/**
	 * Request on the {@link Socket}.
	 */
	private static class SocketRequest<R> implements ResponseWriter {

		/**
		 * {@link AcceptedSocketServicer}.
		 */
		private final AcceptedSocketServicer<R> acceptedSocket;

		/**
		 * <p>
		 * Head request {@link StreamBuffer} of the linked list of {@link StreamBuffer}
		 * instances.
		 * <p>
		 * These are the read {@link StreamBuffer} instances filled since the previous
		 * {@link SocketRequest}. They contain bytes of this {@link SocketRequest} and
		 * possibly bytes of earlier pipelined {@link SocketRequest} instances, but
		 * never bytes of a later {@link SocketRequest}. Therefore, they are only
		 * released once this and all earlier {@link SocketRequest} instances have
		 * written their response.
		 */
		private StreamBuffer<ByteBuffer> headRequestBuffer;

		/**
		 * {@link ResponseHeaderWriter}.
		 */
		private ResponseHeaderWriter responseHeaderWriter;

		/**
		 * Head response {@link StreamBuffer} of the linked list of {@link StreamBuffer}
		 * instances.
		 */
		private StreamBuffer<ByteBuffer> headResponseBuffer = null;

		/**
		 * Indicates if the response has been written. Until written, the request is
		 * being serviced and may read the request {@link StreamBuffer} instances.
		 */
		private boolean isResponseWritten = false;

		/**
		 * Next {@link SocketRequest}.
		 */
		private SocketRequest<R> next = null;

		/**
		 * {@link ProcessManager}.
		 */
		private ProcessManager processManager = null;

		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocket    {@link AcceptedSocketServicer}.
		 * @param headRequestBuffer Request {@link StreamBuffer} instances.
		 */
		private SocketRequest(AcceptedSocketServicer<R> acceptedSocket, StreamBuffer<ByteBuffer> headRequestBuffer) {
			this.acceptedSocket = acceptedSocket;
			this.headRequestBuffer = headRequestBuffer;
		}

		/*
		 * ================== ResponseWriter ==================
		 */

		@Override
		public StreamBufferPool<ByteBuffer> getStreamBufferPool() {
			return this.acceptedSocket.socketListener.bufferPool;
		}

		@Override
		public void execute(SocketRunnable runnable) {
			this.acceptedSocket.execute(runnable);
		}

		@Override
		public final void write(ResponseHeaderWriter responseHeaderWriter,
				StreamBuffer<ByteBuffer> headResponseBuffers) {

			// Appropriately write the response based on thread safety
			if (this.acceptedSocket.socketListener.isSocketListenerThread()) {
				this.acceptedSocket.unsafeWriteResponse(this, responseHeaderWriter, headResponseBuffers);

			} else {
				// Writes to the request, so may happen in any order
				this.acceptedSocket.socketListener.safeWriteSocketHandler.safeWriteResponse(this.acceptedSocket, this,
						responseHeaderWriter, headResponseBuffers);
			}
		}

		@Override
		public void closeConnection(Throwable failure) {
			this.acceptedSocket.closeConnection(failure);
		}
	}

	/**
	 * Handles safely flushing the write {@link StreamBuffer} instances to the
	 * {@link Socket}.
	 */
	private static class BulkFlushWritesHandler extends AbstractSafeReadHandler<AcceptedSocketServicer<?>> {

		/**
		 * Instantiate.
		 * 
		 * @param flushWritesPipe Notify flush writes {@link Pipe}.
		 * @param readBuffer      {@link StreamBuffer} to read notifications.
		 */
		private BulkFlushWritesHandler(Pipe flushWritesPipe, StreamBuffer<ByteBuffer> readBuffer) {
			super(flushWritesPipe, readBuffer);
		}

		/**
		 * <p>
		 * Safely writes the response.
		 * <p>
		 * Method is synchronised to ensure data is safe across the {@link Thread}, when
		 * {@link #handleRead()} is invoked by the {@link SocketListener}
		 * {@link Thread}.
		 * 
		 * @param acceptedSocket {@link AcceptedSocketServicer}.
		 */
		private final <R> void bulkFlushWrites(AcceptedSocketServicer<R> acceptedSocket) {
			this.sendUnsafeEvent(acceptedSocket);
		}

		/*
		 * ============== AbstractSafeReadHandler ================
		 */

		@Override
		protected void safelyHandleEvent(AcceptedSocketServicer<?> servicer) {
			try {
				servicer.unsafeFlushWrites();
			} catch (Throwable ex) {
				// Failure is only for the connection being flushed
				servicer.unsafeCloseConnection(ex);
			}
		}
	}

	/**
	 * Safely closes connection handler.
	 */
	private static class SafeCloseConnectionHandler extends AbstractSafeReadHandler<SafeCloseConnection> {

		/**
		 * Instantiate.
		 * 
		 * @param closeConnectionPipe Close connection {@link Pipe}.
		 * @param readBuffer          {@link StreamBuffer} to read notifications.
		 */
		private SafeCloseConnectionHandler(Pipe closeConnectionPipe, StreamBuffer<ByteBuffer> readBuffer) {
			super(closeConnectionPipe, readBuffer);
		}

		/**
		 * Safely closes the connection.
		 * 
		 * @param acceptedSocket {@link AcceptedSocketServicer} to close.
		 * @param exception      Possible {@link Throwable} for cause of closing
		 *                       connection.
		 */
		private final void safeCloseConnection(AcceptedSocketServicer<?> acceptedSocket, Throwable exception) {
			this.sendUnsafeEvent(new SafeCloseConnection(acceptedSocket, exception));
		}

		/*
		 * ============== AbstractSafeReadHandler ================
		 */

		@Override
		protected void safelyHandleEvent(SafeCloseConnection connection) {
			connection.acceptedSocket.unsafeCloseConnection(connection.exception);
		}
	}

	/**
	 * Safe close connection.
	 */
	private static class SafeCloseConnection {

		/**
		 * {@link AcceptedSocketServicer} to close.
		 */
		private final AcceptedSocketServicer<?> acceptedSocket;

		/**
		 * Possible {@link Throwable} for cuase of closing the connection.
		 * <code>null</code> if normal close.
		 */
		private final Throwable exception;

		/**
		 * Instantiate.
		 * 
		 * @param acceptedSocket {@link AcceptedSocketServicer} to close.
		 * @param exception      Possible {@link Throwable} for cuase of closing the
		 *                       connection. <code>null</code> if normal close.
		 */
		public SafeCloseConnection(AcceptedSocketServicer<?> acceptedSocket, Throwable exception) {
			this.acceptedSocket = acceptedSocket;
			this.exception = exception;
		}
	}

	/**
	 * Shutdown handler.
	 */
	private static class ShutdownReadHandler extends AbstractReadHandler {

		/**
		 * Listener to shut down.
		 */
		private final SocketListener listener;

		/**
		 * Instantiate.
		 * 
		 * @param channel    {@link ReadableByteChannel}.
		 * @param listener   {@link SocketListener} to shut down.
		 * @param readBuffer {@link StreamBuffer} to read notifications.
		 */
		private ShutdownReadHandler(ReadableByteChannel channel, SocketListener listener,
				StreamBuffer<ByteBuffer> readBuffer) {
			super(channel);
			this.listener = listener;
			this.readBuffer = readBuffer;
		}

		/*
		 * ============== AbstractReadHandler ================
		 */

		@Override
		public void prepareForRead() {
			// Clear the read buffer (as just notification)
			this.readBuffer.pooledBuffer.clear();
		}

		@Override
		public final void handleRead(long bytesRead, boolean isNewBuffer) {

			// Terminate all keys
			for (SelectionKey key : this.listener.selector.keys()) {
				SocketManager.terminteSelectionKey(true, key, this.listener, null);
			}

			// Flag to shutdown
			this.listener.isShutdown = true;
		}
	}

}
