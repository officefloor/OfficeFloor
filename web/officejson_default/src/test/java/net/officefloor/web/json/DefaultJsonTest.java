/*-
 * #%L
 * JSON default for Web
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

package net.officefloor.web.json;

import java.util.concurrent.RejectedExecutionException;

import tools.jackson.databind.ObjectMapper;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.test.OfficeFrameTestCase;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.server.http.mock.MockHttpResponse;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.web.HttpObject;
import net.officefloor.web.ObjectResponse;
import net.officefloor.web.compile.WebCompileOfficeFloor;

/**
 * Ensure can use Jackson to parse and response with JSON.
 * 
 * @author Daniel Sagenschneider
 */
public class DefaultJsonTest extends OfficeFrameTestCase {

	/**
	 * {@link WebCompileOfficeFloor}.
	 */
	private final WebCompileOfficeFloor compile = new WebCompileOfficeFloor();

	/**
	 * {@link MockHttpServer}.
	 */
	private MockHttpServer server;

	/**
	 * {@link OfficeFloor}.
	 */
	private OfficeFloor officeFloor;

	@Override
	protected void setUp() throws Exception {
		this.compile.mockHttpServer((server) -> this.server = server);
	}

	@Override
	protected void tearDown() throws Exception {
		if (this.officeFloor != null) {
			this.officeFloor.closeOfficeFloor();
		}
	}

	/**
	 * Ensure can parse and response with JSON via Jackson.
	 */
	public void testJacksonJson() throws Exception {

		// Configure the server
		this.compile.web((context) -> {
			context.link(false, "POST", "/path", MockJacksonJson.class);
		});
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();

		// Send the request
		MockHttpResponse response = this.server.send(MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
				.header("Content-Type", "application/json").entity("{ \"input\": \"INPUT\" }"));
		response.assertResponse(200, "{\"output\":\"OUTPUT\"}");
	}

	public static class MockJacksonJson {
		public void service(InputObject input, ObjectResponse<OutputObject> response) {
			assertEquals("Incorrect JSON input", "INPUT", input.getInput());
			response.send(new OutputObject("OUTPUT"));
		}
	}

	/**
	 * Ensure JSON that cannot be read is a bad request, and the parse error,
	 * which can quote the request, is not sent back.
	 */
	public void testInvalidJson() throws Exception {

		// Configure the server
		this.compile.web((context) -> {
			context.link(false, "POST", "/path", MockJacksonJson.class);
		});
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();

		// Not JSON, malformed JSON and the wrong type are all bad requests
		for (String entity : new String[] { "SECRET_VALUE", "{ \"input\": SECRET_VALUE }",
				"{ \"input\": { \"SECRET_VALUE\": 1 } }" }) {
			for (String accept : new String[] { null, "application/json", "text/plain" }) {
				MockHttpRequestBuilder request = MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
						.header("Content-Type", "application/json").entity(entity);
				if (accept != null) {
					request.header("Accept", accept);
				}
				MockHttpResponse response = this.server.send(request);
				String body = response.getEntity(null);
				assertEquals("Should be bad request for " + entity + " (" + accept + "): " + body, 400,
						response.getStatus().getStatusCode());
				assertFalse("Must not quote request for " + entity + " (" + accept + "): " + body,
						body.contains("SECRET_VALUE"));
			}
		}
	}

	/**
	 * Ensure describes where the JSON is invalid.
	 */
	public void testDescribeInvalidJson() throws Exception {

		// Configure the server
		this.compile.web((context) -> {
			context.link(false, "POST", "/path", MockJacksonJson.class);
		});
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();

		// Ensure describes in JSON
		this.doInvalidJsonTest("{\n  \"input\": SECRET_VALUE }", null, "application/json",
				"{\"error\":\"Invalid JSON at line 2, column [0-9]+\"}");
		this.doInvalidJsonTest("{\n\n  \"input\": { \"a\": 1 } }", "application/json", "application/json",
				"{\"error\":\"JSON does not match the expected format at line 3, column [0-9]+\"}");
		this.doInvalidJsonTest("", null, "application/json", "{\"error\":\".+\"}");

		// Ensure still describes if JSON not accepted
		this.doInvalidJsonTest("not json", "text/plain", "text/plain", "Invalid JSON at line 1, column [0-9]+");
	}

	private void doInvalidJsonTest(String entity, String accept, String expectedContentType, String expectedEntity) {
		MockHttpRequestBuilder request = MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
				.header("Content-Type", "application/json").entity(entity);
		if (accept != null) {
			request.header("Accept", accept);
		}
		MockHttpResponse response = this.server.send(request);
		assertEquals("Should be bad request", 400, response.getStatus().getStatusCode());
		String body = response.getEntity(null);
		assertTrue("Incorrect body: " + body, body.matches(expectedEntity.replace("{", "\\{").replace("}", "\\}")));
		assertEquals("Incorrect content type", expectedContentType,
				response.getHeader("content-type").getValue().split(";")[0]);
	}

	/**
	 * Ensure can decorate the {@link ObjectMapper}.
	 */
	public void testJacksonDecorateRequest() throws Exception {

		// Enable decoration
		MockObjectMapperParserDecorator.isDecorate = true;
		try {
			// Configure the server
			this.compile.web((context) -> {
				context.link(false, "POST", "/path", MockJacksonJson.class);
			});
			this.officeFloor = this.compile.compileAndOpenOfficeFloor();

			// Send the request
			MockHttpResponse response = this.server.send(MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
					.header("Content-Type", "application/json").entity("{ \"input\": \"INPUT\", \"ignored\": true }"));
			response.assertResponse(200, "{\"output\":\"OUTPUT\"}");

		} finally {
			MockObjectMapperParserDecorator.isDecorate = false;
		}
	}

	/**
	 * Ensure can decorate the {@link ObjectMapper}.
	 */
	public void testJacksonDecorateResponse() throws Exception {

		// Enable decoration
		MockObjectMapperResponderDecorator.isDecorate = true;
		try {

			// Configure the server
			this.compile.web((context) -> {
				context.link(false, "POST", "/path", MockJacksonJson.class);
			});
			this.officeFloor = this.compile.compileAndOpenOfficeFloor();

			// Send the request
			MockHttpResponse response = this.server.send(MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
					.header("Content-Type", "application/json").entity("{ \"input\": \"INPUT\" }"));
			response.assertResponse(200, "{" + END_OF_LINE + "  \"output\" : \"OUTPUT\"" + END_OF_LINE + "}");

		} finally {
			MockObjectMapperResponderDecorator.isDecorate = false;
		}
	}

	@Data
	@HttpObject
	public static class InputObject {
		private String input;
	}

	@Data
	@NoArgsConstructor
	@AllArgsConstructor
	public static class OutputObject {
		private String output;
	}

	/**
	 * Ensure the message of a failure is not sent, as it describes the insides of
	 * the application (for example a SQL statement).
	 */
	public void testNotSendMessageOfFailure() throws Exception {
		this.doErrorTest(new Exception("select * from secret_table"), 500, "{\"error\":\"Internal Server Error\"}");
	}

	/**
	 * Ensure the type of the failure is not sent, when the failure has no message.
	 */
	public void testNotSendTypeOfFailure() throws Exception {
		this.doErrorTest(new NullPointerException(), 500, "{\"error\":\"Internal Server Error\"}");
	}

	/**
	 * Ensure the error is for the status of the response.
	 */
	public void testErrorForStatus() throws Exception {
		this.doErrorTest(new RejectedExecutionException("pool-7-thread-3 rejected"), 503,
				"{\"error\":\"Service Unavailable\"}");
	}

	/**
	 * Undertakes the error test.
	 * 
	 * @param failure        Failure in servicing.
	 * @param expectedStatus Expected status.
	 * @param expectedEntity Expected entity.
	 */
	private void doErrorTest(Exception failure, int expectedStatus, String expectedEntity) throws Exception {

		// Configure the server (once)
		if (this.officeFloor == null) {
			this.compile.web((context) -> {
				context.link(false, "/path", MockJacksonException.class);
			});
			this.officeFloor = this.compile.compileAndOpenOfficeFloor();
		}

		// Send the request
		MockJacksonException.failure = failure;
		MockHttpResponse response = this.server
				.send(MockHttpServer.mockRequest("/path").header("accept", "application/json"));
		response.assertResponse(expectedStatus, expectedEntity);
	}

	public static class MockJacksonException {

		private static Exception failure;

		public void service() throws Exception {
			throw failure;
		}
	}

}
