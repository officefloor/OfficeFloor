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
import net.officefloor.frame.impl.spi.team.ThreadLocalAwareTeamSource;
import net.officefloor.server.http.impl.HttpServerLocationImpl;
import net.officefloor.server.ssl.OfficeFloorDefaultSslContextSource;

/**
 * Tests the {@link HttpServerSocketManagedObjectSource}.
 * 
 * @author Daniel Sagenschneider
 */
public class HttpServerSocketManagedObjectSourceTest {

	private OfficeFloor officeFloor;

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
	 * Mock section for GET.
	 */
	public static class MockGetSection {

		public void service(ServerHttpConnection connection) throws IOException {
			// Nothing
		}
	}

}
