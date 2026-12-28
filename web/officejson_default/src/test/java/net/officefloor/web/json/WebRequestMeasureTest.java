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

import java.lang.management.ManagementFactory;

import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.test.OfficeFrameTestCase;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.mock.MockHttpResponse;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.web.HttpQueryParameter;
import net.officefloor.web.ObjectResponse;
import net.officefloor.web.compile.WebCompileOfficeFloor;
import net.officefloor.web.json.DefaultJsonTest.InputObject;
import net.officefloor.web.json.DefaultJsonTest.OutputObject;

/**
 * Measures the cost of servicing a web request (time and memory allocated).
 * <p>
 * This reports the measures (lines starting <code>MEASURE</code>) and only
 * asserts the responses.
 *
 * @author Daniel Sagenschneider
 */
public class WebRequestMeasureTest extends OfficeFrameTestCase {

	/**
	 * Number of requests to measure.
	 */
	private static final int REQUEST_COUNT = Integer.getInteger("officefloor.measure.request.count", 50_000);

	private final WebCompileOfficeFloor compile = new WebCompileOfficeFloor();

	private MockHttpServer server;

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
	 * Measures JSON request to JSON response.
	 */
	@StressTest
	public void testJson() throws Exception {
		this.compile.web((context) -> context.link(false, "POST", "/path", JsonService.class));
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();
		this.doMeasure("JSON request and response", () -> {
			MockHttpResponse response = this.server.send(MockHttpServer.mockRequest("/path").method(HttpMethod.POST)
					.header("Content-Type", "application/json").entity("{ \"input\": \"INPUT\" }")
					.setEfficientForStressTests(true));
			response.assertResponse(200, "{\"output\":\"OUTPUT\"}");
		});
	}

	public static class JsonService {
		public void service(InputObject input, ObjectResponse<OutputObject> response) {
			response.send(new OutputObject("OUTPUT"));
		}
	}

	/**
	 * Measures request with query parameters.
	 */
	@StressTest
	public void testQueryParameters() throws Exception {
		this.compile.web((context) -> context.link(false, "GET", "/path", ParametersService.class));
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();
		this.doMeasure("5 query parameters (of 10 in request)", () -> {
			MockHttpResponse response = this.server
					.send(MockHttpServer.mockRequest("/path?a=1&b=2&c=3&d=4&e=5&f=6&g=7&h=8&i=9&j=10")
							.header("cookie", "one=1; two=2").setEfficientForStressTests(true));
			response.assertResponse(204, "");
		});
	}

	public static class ParametersService {
		public void service(@HttpQueryParameter("a") String a, @HttpQueryParameter("c") String c,
				@HttpQueryParameter("e") String e, @HttpQueryParameter("g") String g,
				@HttpQueryParameter("j") String j) {
			assertEquals("Incorrect parameters", "1,3,5,7,10", a + "," + c + "," + e + "," + g + "," + j);
		}
	}

	/**
	 * Measures request with no parameters (to compare with query parameters).
	 */
	@StressTest
	public void testNoParameters() throws Exception {
		this.compile.web((context) -> context.link(false, "GET", "/path", NoParametersService.class));
		this.officeFloor = this.compile.compileAndOpenOfficeFloor();
		this.doMeasure("no parameters (of 10 in request)", () -> {
			MockHttpResponse response = this.server
					.send(MockHttpServer.mockRequest("/path?a=1&b=2&c=3&d=4&e=5&f=6&g=7&h=8&i=9&j=10")
							.header("cookie", "one=1; two=2").setEfficientForStressTests(true));
			response.assertResponse(204, "");
		});
	}

	public static class NoParametersService {
		public void service() {
		}
	}

	/**
	 * Request to measure.
	 */
	private static interface Request {
		void send() throws Exception;
	}

	/**
	 * Undertakes the measure.
	 */
	private void doMeasure(String description, Request request) throws Exception {

		// Warm up
		for (int i = 0; i < REQUEST_COUNT; i++) {
			request.send();
		}

		// Measure
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory
				.getThreadMXBean();
		long threadId = Thread.currentThread().getId();
		long startBytes = threads.getThreadAllocatedBytes(threadId);
		long startTime = System.nanoTime();
		for (int i = 0; i < REQUEST_COUNT; i++) {
			request.send();
		}
		long nanos = System.nanoTime() - startTime;
		long bytes = threads.getThreadAllocatedBytes(threadId) - startBytes;
		System.out.println("MEASURE " + description + ": " + (nanos / REQUEST_COUNT) + " ns per request, "
				+ (bytes / REQUEST_COUNT) + " bytes per request (includes the mock client)");
	}

}
