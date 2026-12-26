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

package net.officefloor.server.http;

import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.function.Supplier;

import net.officefloor.frame.api.escalate.Escalation;
import net.officefloor.frame.api.manage.ProcessManager;
import net.officefloor.server.RequestHandler;
import net.officefloor.server.RequestServicer;
import net.officefloor.server.RequestServicerFactory;
import net.officefloor.server.ResponseWriter;
import net.officefloor.server.SocketServicer;
import net.officefloor.server.SocketServicerFactory;
import net.officefloor.server.http.impl.NonMaterialisedHttpHeaders;
import net.officefloor.server.http.impl.ProcessAwareServerHttpConnectionManagedObject;
import net.officefloor.server.http.parse.HttpRequestParser;
import net.officefloor.server.http.parse.HttpRequestParser.HttpRequestParserMetaData;
import net.officefloor.server.stream.StreamBuffer;
import net.officefloor.server.stream.impl.ByteSequence;

/**
 * {@link SocketServicerFactory} and {@link RequestServicerFactory} to use the
 * {@link HttpRequestParser} to produce {@link ServerHttpConnection} instances
 * for servicing.
 * 
 * @author Daniel Sagenschneider
 */
public abstract class AbstractHttpServicerFactory
		implements SocketServicerFactory<HttpRequestParser>, RequestServicerFactory<HttpRequestParser> {

	private static final byte[] SPACE = " ".getBytes(ServerHttpConnection.HTTP_CHARSET);
	private static byte[] HEADER_EOLN = "\r\n".getBytes(ServerHttpConnection.HTTP_CHARSET);
	private static byte[] COLON_SPACE = ": ".getBytes(ServerHttpConnection.HTTP_CHARSET);

	private static final HttpHeaderName CONTENT_LENGTH_NAME = new HttpHeaderName("Content-Length");
	private static final HttpHeaderName CONTENT_TYPE_NAME = new HttpHeaderName("Content-Type");

	private static final ProcessManager FAIL_PROCESSING = () -> {
		// nothing to cancel, as already failed
	};

	/**
	 * {@link HttpServerLocation}.
	 */
	private final HttpServerLocation serverLocation;

	/**
	 * Indicates if over secure {@link Socket}.
	 */
	private final boolean isSecure;

	/**
	 * {@link HttpRequestParserMetaData}.
	 */
	private final HttpRequestParserMetaData metaData;

	/**
	 * <code>Server</code> {@link HttpHeaderValue}.
	 */
	private final HttpHeaderValue serverName;

	/**
	 * {@link DateHttpHeaderClock}.
	 */
	private final DateHttpHeaderClock dateHttpHeaderClock;

	/**
	 * Indicates if include the {@link Escalation} stack trace in the
	 * {@link HttpResponse}.
	 */
	private boolean isIncludeEscalationStackTrace;

	/**
	 * Services the {@link ProcessAwareServerHttpConnectionManagedObject}.
	 * 
	 * @param connection {@link ProcessAwareServerHttpConnectionManagedObject}.
	 * @return {@link ProcessManager} to servicing the
	 *         {@link ProcessAwareServerHttpConnectionManagedObject}.
	 * @throws IOException   If IO failure.
	 * @throws HttpException If HTTP failure.
	 */
	protected abstract ProcessManager service(ProcessAwareServerHttpConnectionManagedObject<ByteBuffer> connection)
			throws IOException, HttpException;

	/*
	 * =============== SocketServicerFactory =================
	 */

	@Override
	public SocketServicer<HttpRequestParser> createSocketServicer(RequestHandler<HttpRequestParser> requestHandler) {
		return new HttpServicer(requestHandler);
	}

	/*
	 * =============== RequestServicerFactory ================
	 */

	@Override
	public RequestServicer<HttpRequestParser> createRequestServicer(SocketServicer<HttpRequestParser> socketServicer) {
		return (HttpServicer) socketServicer;
	}

	/**
	 * Instantiate.
	 * 
	 * @param serverLocation                {@link HttpServerLocation}.
	 * @param isSecure                      Indicates if over secure {@link Socket}.
	 * @param metaData                      {@link HttpRequestParserMetaData}.
	 * @param serverName                    <code>Server</code>
	 *                                      {@link HttpHeaderValue}.
	 * @param dateHttpHeaderClock           {@link DateHttpHeaderClock}.
	 * @param isIncludeEscalationStackTrace Indicates whether to include the
	 *                                      {@link Escalation} stack trace in
	 *                                      {@link HttpResponse}.
	 */
	public AbstractHttpServicerFactory(HttpServerLocation serverLocation, boolean isSecure,
			HttpRequestParserMetaData metaData, HttpHeaderValue serverName, DateHttpHeaderClock dateHttpHeaderClock,
			boolean isIncludeEscalationStackTrace) {
		this.serverLocation = serverLocation;
		this.isSecure = isSecure;
		this.metaData = metaData;
		this.serverName = serverName;
		this.dateHttpHeaderClock = dateHttpHeaderClock;
		this.isIncludeEscalationStackTrace = isIncludeEscalationStackTrace;
	}

	/**
	 * HTTP servicer.
	 */
	private class HttpServicer extends HttpRequestParser
			implements SocketServicer<HttpRequestParser>, RequestServicer<HttpRequestParser> {

		/**
		 * {@link RequestHandler}.
		 */
		private final RequestHandler<HttpRequestParser> requestHandler;

		/**
		 * {@link HttpException} in attempting to parse {@link HttpRequest}.
		 */
		private HttpException parseFailure = null;

		/**
		 * Indicates if data has been provided to parse.
		 */
		private boolean isDataProvided = false;

		/**
		 * Instantiate.
		 * 
		 * @param requestHandler {@link RequestHandler}.
		 */
		private HttpServicer(RequestHandler<HttpRequestParser> requestHandler) {
			super(AbstractHttpServicerFactory.this.metaData);
			this.requestHandler = requestHandler;
		}

		/*
		 * ===================== SocketServicer ======================
		 */

		@Override
		public void service(StreamBuffer<ByteBuffer> readBuffer, long bytesRead, boolean isNewBuffer)
				throws IOException {

			// Ignore further data after failing to parse a request.
			// (Not known where the next request starts, so the connection is closing)
			if (this.parseFailure != null) {
				return;
			}

			// Add the buffer
			this.appendStreamBuffer(readBuffer);
			this.isDataProvided = true;

			// Parse out the requests
			this.parseRequests();
		}

		@Override
		public void resume() throws IOException {

			// Nothing to resume if no data (or failed to parse a request)
			if ((!this.isDataProvided) || (this.parseFailure != null)) {
				return;
			}

			// Reading again, so parse the remaining requests from the data already read
			this.parseRequests();
		}

		/**
		 * Parses the requests from the data provided.
		 * 
		 * @throws IOException If fails to handle a request.
		 */
		private void parseRequests() throws IOException {
			try {
				// Only parse the next request if reading input.
				// (If not reading, there are too many requests being serviced or the client
				// is not reading the responses. The data is kept, with it parsed on resume.)
				while ((this.parseFailure == null) && this.requestHandler.isReadingInput() && this.parse()) {

					// Create request from parser
					this.requestHandler.handleRequest(this);
				}
			} catch (HttpException ex) {
				// Failed to parse request, so respond with the failure
				this.parseFailure = ex;
				this.requestHandler.handleRequest(this);

				// Not known where the next request starts, so no further requests.
				// Close the connection once the requests so far have their responses sent.
				this.requestHandler.closeConnectionAfterResponses();
			}
		}

		/*
		 * ===================== RequestServicer ====================
		 */

		@Override
		public ProcessManager service(HttpRequestParser request, ResponseWriter responseWriter) {

			// Determine if parse failure
			if (this.parseFailure != null) {
				// Write parse failure
				responseWriter.write((responseHead, socketBufferPool) -> {
					this.parseFailure.writeHttpResponse(HttpVersion.HTTP_1_1,
							AbstractHttpServicerFactory.this.isIncludeEscalationStackTrace, responseHead,
							socketBufferPool);
				}, null);
				return FAIL_PROCESSING;
			}

			// Request ready, so obtain details
			Supplier<HttpMethod> methodSupplier = this.getMethod();
			Supplier<String> requestUriSupplier = this.getRequestURI();
			HttpVersion version = this.getVersion();
			NonMaterialisedHttpHeaders requestHeaders = this.getHeaders();
			ByteSequence requestEntity = this.getEntity();

			// Create the HTTP response writer
			HttpResponseWriter<ByteBuffer> writer = (responseVersion, status, httpHeader, httpCookie, contentLength,
					contentType, content) -> {

						// Write the response
						responseWriter.write((responseHead, socketBufferPool) -> {

							// Write the status line
							responseVersion.write(responseHead, socketBufferPool);
							StreamBuffer.write(SPACE, 0, SPACE.length, responseHead, socketBufferPool);
							status.write(responseHead, socketBufferPool);
							StreamBuffer.write(HEADER_EOLN, 0, HEADER_EOLN.length, responseHead, socketBufferPool);

							// Write the headers
							if (contentType != null) {
								CONTENT_TYPE_NAME.write(responseHead, socketBufferPool);
								StreamBuffer.write(COLON_SPACE, 0, COLON_SPACE.length, responseHead, socketBufferPool);
								contentType.write(responseHead, socketBufferPool);
								StreamBuffer.write(HEADER_EOLN, 0, HEADER_EOLN.length, responseHead, socketBufferPool);
							}
							if (contentLength >= 0) {
								CONTENT_LENGTH_NAME.write(responseHead, socketBufferPool);
								StreamBuffer.write(COLON_SPACE, 0, COLON_SPACE.length, responseHead, socketBufferPool);
								StreamBuffer.write(contentLength, responseHead, socketBufferPool);
								StreamBuffer.write(HEADER_EOLN, 0, HEADER_EOLN.length, responseHead, socketBufferPool);
							}
							WritableHttpHeader header = httpHeader;
							while (header != null) {
								header.write(responseHead, socketBufferPool);
								header = header.next;
							}
							WritableHttpCookie cookie = httpCookie;
							while (cookie != null) {
								cookie.write(responseHead, socketBufferPool);
								cookie = cookie.next;
							}
							StreamBuffer.write(HEADER_EOLN, 0, HEADER_EOLN.length, responseHead, socketBufferPool);

						}, content);
					};

			// Create the connection
			ProcessAwareServerHttpConnectionManagedObject<ByteBuffer> connection = new ProcessAwareServerHttpConnectionManagedObject<ByteBuffer>(
					AbstractHttpServicerFactory.this.serverLocation, AbstractHttpServicerFactory.this.isSecure,
					methodSupplier, requestUriSupplier, version, requestHeaders, requestEntity,
					AbstractHttpServicerFactory.this.serverName, AbstractHttpServicerFactory.this.dateHttpHeaderClock,
					AbstractHttpServicerFactory.this.isIncludeEscalationStackTrace, writer,
					this.requestHandler.getStreamBufferPool());

			try {
				try {
					// Service the connection
					return AbstractHttpServicerFactory.this.service(connection);

				} catch (IOException ex) {
					// Propagate as HTTP exception
					// (message of exception is not a status message, as may contain anything)
					throw new HttpException(HttpStatus.INTERNAL_SERVER_ERROR, ex);
				}
			} catch (HttpException ex) {
				// Send HTTP exception
				responseWriter.write((responseHead, socketBufferPool) -> {
					ex.writeHttpResponse(version, AbstractHttpServicerFactory.this.isIncludeEscalationStackTrace,
							responseHead, socketBufferPool);
				}, null);
				return FAIL_PROCESSING;
			}
		}

	}

}
