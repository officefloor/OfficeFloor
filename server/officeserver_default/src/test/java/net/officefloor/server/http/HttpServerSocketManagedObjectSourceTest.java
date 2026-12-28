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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;

import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import net.officefloor.compile.impl.ApplicationOfficeFloorSource;
import net.officefloor.compile.managedobject.ManagedObjectType;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.officefloor.DeployedOffice;
import net.officefloor.compile.spi.officefloor.OfficeFloorDeployer;
import net.officefloor.compile.spi.officefloor.OfficeFloorInputManagedObject;
import net.officefloor.compile.spi.officefloor.OfficeFloorManagedObjectSource;
import net.officefloor.compile.spi.officefloor.OfficeFloorTeam;
import net.officefloor.compile.test.managedobject.ManagedObjectLoaderUtil;
import net.officefloor.compile.test.managedobject.ManagedObjectTypeBuilder;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.Office;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.team.ThreadLocalAwareTeam;
import net.officefloor.frame.impl.spi.team.ExecutorCachedTeamSource;
import net.officefloor.frame.test.MockClockFactory;
import net.officefloor.frame.impl.spi.team.ThreadLocalAwareTeamSource;
import net.officefloor.server.http.impl.HttpServerLocationImpl;
import net.officefloor.server.ssl.OfficeFloorDefaultSslContextSource;
import net.officefloor.test.StressTest;

/**
 * Tests the {@link HttpServerSocketManagedObjectSource}.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpServerSocketManagedObjectSourceTest {

	private OfficeFloor officeFloor;

	/**
	 * {@link MockClockFactory} to control the time. <code>null</code> to use the
	 * actual time.
	 */
	private MockClockFactory clockFactory = null;

	@AfterEach
	protected void tearDown() throws Exception {

		// Ensure close OfficeFloor
		if (this.officeFloor != null) {
			this.officeFloor.closeOfficeFloor();
		}
	}

	/**
	 * Ensure valid {@link HttpServerSocketManagedObjectSource}
	 * {@link ManagedObjectType}.
	 */
	@Test
	public void validateHttpType() throws Exception {

		// Create the expected type
		ManagedObjectTypeBuilder type = ManagedObjectLoaderUtil.createManagedObjectTypeBuilder();
		type.setObjectClass(ServerHttpConnection.class);
		type.setInput(true);
		type.addFlow("HANDLE_REQUEST", null, 0, null);
		type.addExecutionStrategy("HTTP_SOCKET_SERVICING");

		// Validate the type
		ManagedObjectLoaderUtil.validateManagedObjectType(type, HttpServerSocketManagedObjectSource.class);
	}

	/**
	 * Ensure valid secure {@link HttpServerSocketManagedObjectSource}
	 * {@link ManagedObjectType}.
	 */
	@Test
	public void validateHttpsType() throws Exception {

		// Create the expected type
		ManagedObjectTypeBuilder type = ManagedObjectLoaderUtil.createManagedObjectTypeBuilder();
		type.setObjectClass(ServerHttpConnection.class);
		type.setInput(true);
		type.addFlow("HANDLE_REQUEST", null, 0, null);
		type.addTeam("SSL_TEAM");
		type.addExecutionStrategy("HTTP_SOCKET_SERVICING");

		// Validate the type
		ManagedObjectLoaderUtil.validateManagedObjectType(type, new HttpServerSocketManagedObjectSource(
				new HttpServerLocationImpl(), null, null, false, SSLContext.getDefault()));
	}

	/**
	 * Ensure can configure and service request.
	 */
	@Test
	public void serviceRequest() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockPostSection.class);

		// Ensure can get response
		try (CloseableHttpClient client = HttpClientTestUtil.createHttpClient()) {
			HttpPost request = new HttpPost("http://localhost:7878");
			request.setEntity(new StringEntity("REQUEST"));
			HttpResponse response = client.execute(request);
			assertEquals(HttpStatus.OK.getStatusCode(), response.getStatusLine().getStatusCode(),
					"Should be succesful");
			assertEquals("header", response.getFirstHeader("test").getValue(), "Incorrect header");
			assertEquals("test=cookie", response.getFirstHeader("set-cookie").getValue(), "Incorrect cookie");
			assertEquals("test", HttpClientTestUtil.entityToString(response), "Incorrect content");
		}
	}

	/**
	 * Ensure can create a secure connection.
	 */
	@Test
	public void secureConnection() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockPostSection.class);

		// Create request
		byte[] request = UsAsciiUtil.convertToHttp("POST / HTTP/1.1\nContent-Length: 7\n\nREQUEST");

		// Create expected response (ignoring rest of data)
		byte[] expectedResponseStart = UsAsciiUtil.convertToHttp("HTTP/1.1 200 OK");

		// Ensure can create a secure connection
		try (Socket socket = OfficeFloorDefaultSslContextSource.createClientSslContext(null).getSocketFactory()
				.createSocket("localhost", 7979)) {
			socket.setSoTimeout(1000);

			// Send the request
			socket.getOutputStream().write(request);

			// Ensure have a response
			byte[] actualResponseStart = new byte[expectedResponseStart.length];
			socket.getInputStream().read(actualResponseStart);
			for (int i = 0; i < expectedResponseStart.length; i++) {
				assertEquals(expectedResponseStart[i], actualResponseStart[i], "Incorrect response byte " + i);
			}
		}
	}

	/**
	 * Ensure can configure and service secure request.
	 */
	@Test
	public void serviceSecureRequest() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockPostSection.class);

		// Ensure can get response
		try (CloseableHttpClient client = HttpClientTestUtil.createHttpClient(true)) {
			HttpPost request = new HttpPost("https://localhost:7979");
			request.setEntity(new StringEntity("REQUEST"));
			HttpResponse response = client.execute(request);
			assertEquals(HttpStatus.OK.getStatusCode(), response.getStatusLine().getStatusCode(),
					"Should be succesful");
			assertEquals("test", HttpClientTestUtil.entityToString(response), "Incorrect content");
		}
	}

	/**
	 * Ensure reject insecure request.
	 */
	@Test
	public void rejectInsecureRequest() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockGetSection.class);

		// Use default SslContext which should not match on cypher
		try (CloseableHttpClient client = HttpClientTestUtil.createHttpClient(false)) {

			// Send request
			try {
				client.execute(new HttpGet("https://localhost:7979"));
				fail("Should not be successful");

			} catch (SSLException ex) {
				// Should have issue connecting
			}
		}
	}

	/**
	 * Ensure can configure and service request with a {@link ThreadLocalAwareTeam}
	 * configured.
	 */
	@Test
	public void serviceRequestWithBlockingTeam() throws Exception {

		// Start non-secure server
		final String THREAD_LOCAL_AWARE_TEAM = "BLOCKING_TEAM";
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));

			// Register thread local aware team (to block invoking thread until serviced)
			OfficeFloorTeam team = deployer.addTeam(THREAD_LOCAL_AWARE_TEAM, new ThreadLocalAwareTeamSource());
			team.requestNoTeamOversight();

			// Register team to the office
			DeployedOffice office = deployer.getDeployedOffice(ApplicationOfficeFloorSource.OFFICE_NAME);
			deployer.link(office.getDeployedOfficeTeam(THREAD_LOCAL_AWARE_TEAM), team);

		}, (architect) -> {
			// Configure blocking team into office
			architect.addOfficeTeam(THREAD_LOCAL_AWARE_TEAM);
		}, MockGetSection.class);

		// Ensure can get response
		try (CloseableHttpClient client = HttpClientTestUtil.createHttpClient()) {
			HttpResponse response = client.execute(new HttpGet("http://localhost:7878"));
			assertEquals(HttpStatus.NO_CONTENT.getStatusCode(), response.getStatusLine().getStatusCode(),
					"Should be succesful");
		}
	}

	/**
	 * Ensure can configure and service secure request with a
	 * {@link ThreadLocalAwareTeam} configured.
	 */
	@Test
	public void serviceSecureRequestWithBlockingTeam() throws Exception {

		// Start secure server
		final String THREAD_LOCAL_AWARE_TEAM = "BLOCKING_TEAM";
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));

			// Register thread local aware team (to block invoking thread until serviced)
			OfficeFloorTeam team = deployer.addTeam(THREAD_LOCAL_AWARE_TEAM, new ThreadLocalAwareTeamSource());
			team.requestNoTeamOversight();

			// Register team to the office
			DeployedOffice office = deployer.getDeployedOffice(ApplicationOfficeFloorSource.OFFICE_NAME);
			deployer.link(office.getDeployedOfficeTeam(THREAD_LOCAL_AWARE_TEAM), team);

		}, (architect) -> {
			// Configure blocking team into office
			architect.addOfficeTeam(THREAD_LOCAL_AWARE_TEAM);
		}, MockGetSection.class);

		// Ensure can get response
		try (CloseableHttpClient client = HttpClientTestUtil.createHttpClient(true)) {
			HttpResponse response = client.execute(new HttpGet("https://localhost:7979"));
			assertEquals(HttpStatus.NO_CONTENT.getStatusCode(), response.getStatusLine().getStatusCode(),
					"Should be succesful");
		}
	}

	/**
	 * <p>
	 * Ensure the connection is closed after failing to parse a request.
	 * <p>
	 * On failing to parse a request, it is not known where the next request
	 * starts. Therefore, the bytes following must not be parsed as further
	 * requests. Otherwise, there are more responses than requests, which a proxy
	 * would provide to the requests of other clients.
	 */
	@Test
	public void closeConnectionAfterParseFailure() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockGetSection.class);

		// Send request that fails to parse, followed by a smuggled request
		try (Socket socket = new Socket("localhost", 7878)) {
			String responses = this.sendRequestsAndReadUntilClosed(socket,
					"POST / HTTP/1.1\nTransfer-Encoding: chunked\n\n4\nTEST\n0\n\nGET /smuggled HTTP/1.1\n\n");
			assertResponses(responses, "HTTP/1.1 501 Transfer-Encoding is not supported");
		}
	}

	/**
	 * Ensure the connection is closed after failing to parse a request over a
	 * secure connection.
	 */
	@Test
	public void closeSecureConnectionAfterParseFailure() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockGetSection.class);

		// Send request that fails to parse, followed by a smuggled request
		try (Socket socket = OfficeFloorDefaultSslContextSource.createClientSslContext(null).getSocketFactory()
				.createSocket("localhost", 7979)) {
			String responses = this.sendRequestsAndReadUntilClosed(socket,
					"POST / HTTP/1.1\nTransfer-Encoding: chunked\n\n4\nTEST\n0\n\nGET /smuggled HTTP/1.1\n\n");
			assertResponses(responses, "HTTP/1.1 501 Transfer-Encoding is not supported");
		}
	}

	/**
	 * Ensure requests before the request failing to parse are still responded to,
	 * before the connection is closed.
	 */
	@Test
	public void respondToRequestsBeforeParseFailure() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockGetSection.class);

		// Send valid request, request that fails to parse, followed by further request
		try (Socket socket = new Socket("localhost", 7878)) {
			String responses = this.sendRequestsAndReadUntilClosed(socket,
					"GET / HTTP/1.1\n\nGET / HTTP/1.1\nContent-Length: 1\nContent-Length: 2\n\nGET /after HTTP/1.1\n\n");
			assertResponses(responses, "HTTP/1.1 204 No Content", "HTTP/1.1 400 Conflicting Content-Length headers");
		}
	}

	/**
	 * <p>
	 * Ensure data arriving after failing to parse a request is discarded.
	 * <p>
	 * This is the data arriving in a later read from the {@link Socket}. It must
	 * not be parsed as further requests, as it is not known where the next request
	 * starts.
	 */
	@Test
	public void discardDataAfterParseFailure() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockGetSection.class);

		try (Socket socket = new Socket("localhost", 7878)) {
			socket.setSoTimeout(3000);

			// Send request that fails to parse
			socket.getOutputStream().write(UsAsciiUtil.convertToHttp("POST / HTTP/1.1\nTransfer-Encoding: chunked\n\n"));
			socket.getOutputStream().flush();

			// Wait for the failure response
			final String FAILURE_STATUS_LINE = "HTTP/1.1 501 Transfer-Encoding is not supported";
			ByteArrayOutputStream responses = new ByteArrayOutputStream();
			responses.write(socket.getInputStream().readNBytes(FAILURE_STATUS_LINE.length()));
			assertEquals(FAILURE_STATUS_LINE, UsAsciiUtil.convertToString(responses.toByteArray()),
					"Should have failure response");

			// Send the entity followed by a smuggled request (arrives in a later read)
			socket.getOutputStream().write(UsAsciiUtil.convertToHttp("4\nTEST\n0\n\nGET /smuggled HTTP/1.1\n\n"));
			socket.getOutputStream().flush();

			// Should be no further responses
			readUntilClosed(socket, responses);
			assertResponses(UsAsciiUtil.convertToString(responses.toByteArray()), FAILURE_STATUS_LINE);
		}
	}

	/**
	 * <p>
	 * Ensure stop servicing pipelined requests while the client is not reading the
	 * responses.
	 * <p>
	 * The pipelined requests arrive together, so are read together. They must not
	 * all be serviced, as their responses would queue in memory.
	 */
	@Test
	public void stopServicingPipelinedRequestsWhileClientNotReadingResponses() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockLargeResponseSection.class);

		try (Socket socket = new Socket("localhost", 7878)) {
			this.doStopServicingPipelinedRequestsWhileClientNotReadingResponsesTest(socket);
		}
	}

	/**
	 * Ensure stop servicing pipelined requests while the client is not reading the
	 * responses of the secure connection.
	 */
	@Test
	public void secureStopServicingPipelinedRequestsWhileClientNotReadingResponses() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockLargeResponseSection.class);

		try (Socket socket = OfficeFloorDefaultSslContextSource.createClientSslContext(null).getSocketFactory()
				.createSocket("localhost", 7979)) {
			this.doStopServicingPipelinedRequestsWhileClientNotReadingResponsesTest(socket);
		}
	}

	/**
	 * Undertakes the test.
	 * 
	 * @param socket {@link Socket} to the server.
	 */
	private void doStopServicingPipelinedRequestsWhileClientNotReadingResponsesTest(Socket socket) throws Exception {
		final int REQUEST_COUNT = 1000;
		final int MAX_QUEUED_RESPONSES = 100;
		MockLargeResponseSection.servicedCount.set(0);
		socket.setSoTimeout(10000);

		// Send the pipelined requests together (without reading the responses)
		StringBuilder requests = new StringBuilder();
		for (int i = 0; i < REQUEST_COUNT; i++) {
			requests.append("GET / HTTP/1.1\n\n");
		}
		socket.getOutputStream().write(UsAsciiUtil.convertToHttp(requests.toString()));
		socket.getOutputStream().flush();

		// Wait until no further requests are being serviced
		int servicedCount = -1;
		while (servicedCount != MockLargeResponseSection.servicedCount.get()) {
			servicedCount = MockLargeResponseSection.servicedCount.get();
			Thread.sleep(500);
		}

		// Responses can not be sent, so should stop servicing the requests
		assertTrue(servicedCount > 0, "Should service some requests");
		assertTrue(servicedCount <= MAX_QUEUED_RESPONSES,
				"Should stop servicing requests while client is not reading the responses (" + servicedCount
						+ " requests serviced with responses of " + MockLargeResponseSection.RESPONSE_SIZE
						+ " bytes)");

		// Client now reads the responses (allowing remaining requests to be serviced)
		final byte[] STATUS_LINE = UsAsciiUtil.convertToHttp("HTTP/1.1 200 OK\n");
		InputStream input = socket.getInputStream();
		byte[] buffer = new byte[64 * 1024];
		int responseCount = 0;
		int statusLineMatch = 0;
		long entityBytes = 0;
		while (responseCount < REQUEST_COUNT || entityBytes < ((long) REQUEST_COUNT * MockLargeResponseSection.RESPONSE_SIZE)) {
			int bytesRead = input.read(buffer);
			assertTrue(bytesRead > 0, "Should receive all responses (received " + responseCount + " with "
					+ entityBytes + " entity bytes)");
			for (int i = 0; i < bytesRead; i++) {
				if (buffer[i] == MockLargeResponseSection.ENTITY_BYTE) {
					entityBytes++;
					statusLineMatch = 0;
				} else if (buffer[i] == STATUS_LINE[statusLineMatch]) {
					statusLineMatch++;
					if (statusLineMatch == STATUS_LINE.length) {
						responseCount++;
						statusLineMatch = 0;
					}
				} else {
					statusLineMatch = (buffer[i] == STATUS_LINE[0]) ? 1 : 0;
				}
			}
		}
		assertEquals(REQUEST_COUNT, responseCount, "Incorrect number of responses");
		assertEquals((long) REQUEST_COUNT * MockLargeResponseSection.RESPONSE_SIZE, entityBytes,
				"Incorrect entity bytes of responses");
		assertEquals(REQUEST_COUNT, MockLargeResponseSection.servicedCount.get(), "Should service all requests");
	}

	/**
	 * Measures the memory allocated (by all threads, including the client of this
	 * test) to service a secure request. This reports the measure (line starting
	 * <code>MEASURE</code>) and only asserts the responses.
	 */
	@StressTest
	public void measureSecureRequests() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockGetSection.class);

		// Measure
		try (Socket socket = OfficeFloorDefaultSslContextSource.createClientSslContext(null).getSocketFactory()
				.createSocket("localhost", 7979)) {
			this.doMeasureRequests("secure request", socket);
		}
	}

	/**
	 * Measures the memory allocated (by all threads, including the client of this
	 * test) to service a request. This reports the measure (line starting
	 * <code>MEASURE</code>) and only asserts the responses.
	 */
	@StressTest
	public void measureRequests() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockGetSection.class);

		// Measure
		try (Socket socket = new Socket("localhost", 7878)) {
			this.doMeasureRequests("request", socket);
		}
	}

	/**
	 * Undertakes measuring requests.
	 */
	private void doMeasureRequests(String description, Socket socket) throws Exception {

		final int REQUEST_COUNT = Integer.getInteger("officefloor.measure.request.count", 20_000);
		final byte[] REQUEST = UsAsciiUtil.convertToHttp("GET / HTTP/1.1\n\n");
		final byte[] END_OF_RESPONSE = UsAsciiUtil.convertToHttp("\n\n");
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory
				.getThreadMXBean();

		{
			socket.setSoTimeout(5000);
			java.io.OutputStream output = socket.getOutputStream();
			InputStream input = socket.getInputStream();
			byte[] buffer = new byte[1024];
			long bytes = 0;
			long nanos = 0;
			for (int run = 0; run < 2; run++) { // first run to warm up
				long startBytes = 0;
				for (long threadBytes : threads.getThreadAllocatedBytes(threads.getAllThreadIds())) {
					startBytes += Math.max(0, threadBytes);
				}
				long startTime = System.nanoTime();
				for (int i = 0; i < REQUEST_COUNT; i++) {

					// Send the request
					output.write(REQUEST);
					output.flush();

					// Read the response (no entity)
					int endMatch = 0;
					while (endMatch < END_OF_RESPONSE.length) {
						int bytesRead = input.read(buffer);
						assertTrue(bytesRead > 0, "Should receive response " + i);
						for (int b = 0; b < bytesRead; b++) {
							endMatch = (buffer[b] == END_OF_RESPONSE[endMatch]) ? (endMatch + 1)
									: ((buffer[b] == END_OF_RESPONSE[0]) ? 1 : 0);
						}
					}
				}
				nanos = System.nanoTime() - startTime;
				long endBytes = 0;
				for (long threadBytes : threads.getThreadAllocatedBytes(threads.getAllThreadIds())) {
					endBytes += Math.max(0, threadBytes);
				}
				bytes = endBytes - startBytes;
			}
			System.out.println("MEASURE " + description + ": " + (bytes / REQUEST_COUNT) + " bytes allocated, "
					+ (nanos / REQUEST_COUNT) + " ns per request (all threads, including the client)");
		}
	}

	/**
	 * <p>
	 * Ensure can service pipelined requests that span multiple TLS records.
	 * <p>
	 * A request responding while being handled has its response encrypted from
	 * within the parsing of the requests. This must not provide the data of the
	 * next TLS record to the parser, as it is part way through the data it already
	 * has.
	 */
	@Test
	public void securePipelinedRequestsSpanningRecords() throws Exception {

		// Start secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTPS_PORT, String.valueOf(7979));
			httpMos.addProperty(HttpServerSocketManagedObjectSource.PROPERTY_SECURE, String.valueOf(true));
			deployer.link(httpMos.getOfficeFloorManagedObjectTeam(HttpServerSocketManagedObjectSource.SSL_TEAM_NAME),
					deployer.addTeam("TEAM", ExecutorCachedTeamSource.class.getName()));
		}, null, MockGetSection.class);

		// Requests to span multiple TLS records (maximum of 16K each)
		final int REQUEST_COUNT = 5000;
		StringBuilder requests = new StringBuilder();
		for (int i = 0; i < REQUEST_COUNT; i++) {
			requests.append("GET / HTTP/1.1\n\n");
		}

		try (Socket socket = OfficeFloorDefaultSslContextSource.createClientSslContext(null).getSocketFactory()
				.createSocket("localhost", 7979)) {
			socket.setSoTimeout(5000);

			// Send the pipelined requests together
			socket.getOutputStream().write(UsAsciiUtil.convertToHttp(requests.toString()));
			socket.getOutputStream().flush();

			// Should receive a successful response for each request
			final byte[] STATUS_LINE = UsAsciiUtil.convertToHttp("HTTP/1.1 204 No Content\n");
			final byte[] FAILURE_STATUS = UsAsciiUtil.convertToHttp("HTTP/1.1 4");
			InputStream input = socket.getInputStream();
			byte[] buffer = new byte[64 * 1024];
			int responseCount = 0;
			int statusLineMatch = 0;
			int failureMatch = 0;
			while (responseCount < REQUEST_COUNT) {
				int bytesRead;
				try {
					bytesRead = input.read(buffer);
				} catch (IOException ex) {
					fail("Should receive all responses (received " + responseCount + ")", ex);
					return;
				}
				assertTrue(bytesRead > 0, "Should receive all responses (received " + responseCount + ")");
				for (int i = 0; i < bytesRead; i++) {
					statusLineMatch = (buffer[i] == STATUS_LINE[statusLineMatch]) ? (statusLineMatch + 1)
							: ((buffer[i] == STATUS_LINE[0]) ? 1 : 0);
					if (statusLineMatch == STATUS_LINE.length) {
						responseCount++;
						statusLineMatch = 0;
					}
					failureMatch = (buffer[i] == FAILURE_STATUS[failureMatch]) ? (failureMatch + 1)
							: ((buffer[i] == FAILURE_STATUS[0]) ? 1 : 0);
					if (failureMatch == FAILURE_STATUS.length) {
						fail("Should not fail request (after " + responseCount + " successful responses)");
					}
				}
			}
		}
	}

	/**
	 * <p>
	 * Ensure an idle connection is closed.
	 * <p>
	 * Otherwise, clients opening connections (and sending nothing further) keep
	 * the connections open without limit.
	 */
	@Test
	public void closeIdleConnection() throws Exception {

		// Start non-secure server (controlling the time)
		final long START_TIME = 1000;
		final int IDLE_TIMEOUT = HttpServerSocketManagedObjectSource.DEFAULT_IDLE_TIMEOUT;
		this.clockFactory = new MockClockFactory(START_TIME);
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockGetSection.class);

		try (Socket socket = new Socket("localhost", 7878)) {
			socket.setSoTimeout(5000);
			final String STATUS_LINE = "HTTP/1.1 204 No Content";
			final byte[] REQUEST = UsAsciiUtil.convertToHttp("GET / HTTP/1.1\n\n");
			ByteArrayOutputStream responses = new ByteArrayOutputStream();

			// Service a request (connection kept open for further requests)
			socket.getOutputStream().write(REQUEST);
			socket.getOutputStream().flush();
			readResponseWithoutEntity(socket, responses);

			// Just before idle timeout, should still service a request
			this.clockFactory.setCurrentTimeSeconds(START_TIME + IDLE_TIMEOUT - 1);
			socket.getOutputStream().write(REQUEST);
			socket.getOutputStream().flush();
			readResponseWithoutEntity(socket, responses);
			assertResponses(UsAsciiUtil.convertToString(responses.toByteArray()), STATUS_LINE, STATUS_LINE);

			// Idle for timeout since last request, so should close connection
			this.clockFactory.setCurrentTimeSeconds(START_TIME + IDLE_TIMEOUT - 1 + IDLE_TIMEOUT);
			readUntilClosed(socket, responses);
			assertResponses(UsAsciiUtil.convertToString(responses.toByteArray()), STATUS_LINE, STATUS_LINE);
		}
	}

	/**
	 * Sends the requests and reads the responses until the server closes the
	 * connection.
	 * 
	 * @param socket   {@link Socket}.
	 * @param requests Requests to send.
	 * @return Responses received.
	 */
	private String sendRequestsAndReadUntilClosed(Socket socket, String requests) throws IOException {

		// Send the requests
		socket.setSoTimeout(3000);
		socket.getOutputStream().write(UsAsciiUtil.convertToHttp(requests));
		socket.getOutputStream().flush();

		// Read until the server closes the connection
		ByteArrayOutputStream responses = new ByteArrayOutputStream();
		readUntilClosed(socket, responses);
		return UsAsciiUtil.convertToString(responses.toByteArray());
	}

	/**
	 * <p>
	 * Ensure cached content in a {@link ByteBuffer} can be written for many
	 * responses.
	 * <p>
	 * Sending the content must not change the {@link ByteBuffer} provided.
	 * Otherwise, only the first response has the content.
	 */
	@Test
	public void writeCachedByteBufferForManyResponses() throws Exception {

		// Start non-secure server
		this.startServer((httpMos, deployer) -> {
			httpMos.addProperty(HttpServerLocation.PROPERTY_HTTP_PORT, String.valueOf(7878));
		}, null, MockCachedByteBufferSection.class);

		// Each response should have the cached content
		java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
		for (int i = 0; i < 3; i++) {
			java.net.http.HttpResponse<String> response = client.send(
					java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:7878/")).build(),
					java.net.http.HttpResponse.BodyHandlers.ofString());
			assertEquals(200, response.statusCode(), "Should be successful (response " + i + ")");
			assertEquals("cached content", response.body(), "Incorrect content (response " + i + ")");
		}
		assertEquals(0, MockCachedByteBufferSection.CACHED_CONTENT.position(),
				"Should not change the cached content buffer");
	}

	public static class MockCachedByteBufferSection {

		private static final ByteBuffer CACHED_CONTENT = ByteBuffer
				.wrap("cached content".getBytes(ServerHttpConnection.DEFAULT_HTTP_ENTITY_CHARSET));

		public void service(ServerHttpConnection connection) throws IOException {
			connection.getResponse().getEntity().write(CACHED_CONTENT);
		}
	}

	/**
	 * Reads a response that has no entity.
	 * 
	 * @param socket    {@link Socket}.
	 * @param responses Loaded with the response.
	 */
	private static void readResponseWithoutEntity(Socket socket, ByteArrayOutputStream responses)
			throws IOException {
		InputStream input = socket.getInputStream();
		int endOfHeadersMatch = 0;
		while (endOfHeadersMatch < 4) {
			int value = input.read();
			assertTrue(value != -1, "Should receive response");
			responses.write(value);
			boolean isExpectCr = ((endOfHeadersMatch % 2) == 0);
			endOfHeadersMatch = (value == (isExpectCr ? '\r' : '\n')) ? (endOfHeadersMatch + 1)
					: ((value == '\r') ? 1 : 0);
		}
	}

	/**
	 * Reads the responses until the server closes the connection. Fails if the
	 * server does not close the connection.
	 * 
	 * @param socket    {@link Socket}.
	 * @param responses Loaded with the responses.
	 */
	private static void readUntilClosed(Socket socket, ByteArrayOutputStream responses) {
		try {
			InputStream input = socket.getInputStream();
			for (int value = input.read(); value != -1; value = input.read()) {
				responses.write(value);
			}
		} catch (IOException ex) {
			// Times out if the server does not close the connection
			fail("Server should close the connection. Received:\n" + UsAsciiUtil.convertToString(responses.toByteArray()),
					ex);
		}
	}

	/**
	 * Asserts the responses.
	 * 
	 * @param responses           Actual responses.
	 * @param expectedStatusLines Expected status lines of the responses, in order.
	 */
	private static void assertResponses(String responses, String... expectedStatusLines) {

		// Ensure the expected responses in order
		int index = 0;
		for (String expectedStatusLine : expectedStatusLines) {
			int statusLineIndex = responses.indexOf(expectedStatusLine, index);
			assertTrue(statusLineIndex >= 0, "Should have response " + expectedStatusLine + "\n\n" + responses);
			index = statusLineIndex + expectedStatusLine.length();
		}

		// Ensure no further responses
		int responseCount = responses.split("HTTP/1\\.1 ", -1).length - 1;
		assertEquals(expectedStatusLines.length, responseCount, "Incorrect number of responses\n\n" + responses);
	}

	/**
	 * Starts the {@link HttpServerSocketManagedObjectSource} to service requests.
	 * 
	 * @param httpConfigurer   Configures the
	 *                         {@link HttpServerSocketManagedObjectSource}.
	 * @param officeConfigurer Configures the {@link Office}.
	 * @param sectionClass     {@link Class} for to service
	 *                         {@link ServerHttpConnection}.
	 */
	private void startServer(BiConsumer<OfficeFloorManagedObjectSource, OfficeFloorDeployer> httpConfigurer,
			Consumer<OfficeArchitect> officeConfigurer, Class<?> sectionClass) throws Exception {

		// Compile the OfficeFloor to service request
		CompileOfficeFloor compile = new CompileOfficeFloor();
		if (this.clockFactory != null) {
			compile.getOfficeFloorCompiler().setClockFactory(this.clockFactory);
		}
		compile.officeFloor((extension) -> {

			// Obtain the OfficeFloor deployer
			OfficeFloorDeployer deployer = extension.getOfficeFloorDeployer();

			// Configure the HTTP managed object source
			OfficeFloorManagedObjectSource httpMos = deployer.addManagedObjectSource("HTTP",
					HttpServerSocketManagedObjectSource.class.getName());
			httpConfigurer.accept(httpMos, deployer);

			// Configure input
			OfficeFloorInputManagedObject inputHttp = deployer.addInputManagedObject("HTTP",
					ServerHttpConnection.class.getName());
			deployer.link(httpMos, inputHttp);

			// Configure office
			DeployedOffice office = extension.getDeployedOffice();
			deployer.link(httpMos.getManagingOffice(), office);

			// Configure handling request
			deployer.link(
					httpMos.getOfficeFloorManagedObjectFlow(
							HttpServerSocketManagedObjectSource.HANDLE_REQUEST_FLOW_NAME),
					office.getDeployedOfficeInput("SECTION", "service"));

		});
		compile.office((extension) -> {

			// Configure handling request
			extension.addSection("SECTION", sectionClass);

			// Provide optional additional configuration
			if (officeConfigurer != null) {
				officeConfigurer.accept(extension.getOfficeArchitect());
			}
		});
		this.officeFloor = compile.compileAndOpenOfficeFloor();
	}

	/**
	 * Mock section for POST.
	 */
	public static class MockPostSection {

		public void service(ServerHttpConnection connection) throws IOException {

			// Ensure have entity
			String requestEntity = EntityUtil.toString(connection.getRequest(), null);
			assertEquals("REQUEST", requestEntity, "Incorrect request entity");

			// Send response
			net.officefloor.server.http.HttpResponse response = connection.getResponse();
			response.getHeaders().addHeader("test", "header");
			response.getCookies().setCookie("test", "cookie");
			response.getEntityWriter().write("test");
		}
	}

	/**
	 * Mock section providing a large response.
	 */
	public static class MockLargeResponseSection {

		public static final int RESPONSE_SIZE = 100 * 1024;

		/**
		 * Byte of the entity. Must not be within the HTTP response status line and
		 * headers.
		 */
		public static final byte ENTITY_BYTE = (byte) '#';

		public static final AtomicInteger servicedCount = new AtomicInteger(0);

		private static final byte[] ENTITY = new byte[RESPONSE_SIZE];

		static {
			java.util.Arrays.fill(ENTITY, ENTITY_BYTE);
		}

		public void service(ServerHttpConnection connection) throws IOException {
			connection.getResponse().getEntity().write(ENTITY);
			servicedCount.incrementAndGet();
		}
	}

	/**
	 * Mock section for GET.
	 */
	public static class MockGetSection {

		public void service(ServerHttpConnection connection) throws IOException {
			// Nothing
		}
	}

}
