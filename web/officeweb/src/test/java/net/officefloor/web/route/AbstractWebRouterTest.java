/*-
 * #%L
 * Web Plug-in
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

package net.officefloor.web.route;

import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.function.ManagedFunctionContext;
import net.officefloor.frame.test.OfficeFrameTestCase;
import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.server.http.mock.MockHttpRequestBuilder;
import net.officefloor.server.http.mock.MockHttpResponse;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.server.http.mock.MockServerHttpConnection;
import net.officefloor.web.HttpInputPath;
import net.officefloor.web.build.HttpPathFactory;
import net.officefloor.web.escalation.NotFoundHttpException;
import net.officefloor.web.state.HttpArgument;

/**
 * Tests the {@link WebRouter}.
 * 
 * @author Daniel Sagenschneider
 */
public abstract class AbstractWebRouterTest extends OfficeFrameTestCase {

	/**
	 * Obtains the context path.
	 * 
	 * @return Context path.
	 */
	protected abstract String getContextPath();

	/**
	 * {@link ManagedFunctionContext}.
	 */
	private static ManagedFunctionContext<?, Indexed> managedFunctionContext;

	/**
	 * Ensure can route root (/) path.
	 */
	public void testRootPath() {
		this.route("/", T("/"));
	}

	/**
	 * Ensure can POST to root (/).
	 */
	public void testPostRoot() {
		this.route(HttpMethod.POST, "/", T(HttpMethod.POST, "/"));
	}

	/**
	 * Ensure can route static path.
	 */
	public void testStaticPath() {
		this.route("/path", T("/path"));
	}

	/**
	 * Ensure can route static path with query string.
	 */
	public void testStaticPathWithQueryString() {
		this.route("/path?query=string", T("/path"));
	}

	/**
	 * Ensure can POST static path with query string.
	 */
	public void testPostPathWithQueryString() {
		this.route(HttpMethod.POST, "/path?query=string", T(HttpMethod.POST, "/path"));
	}

	/**
	 * Should not occur, but including fragment for completeness.
	 */
	public void testStaticPathWithFragment() {
		this.route("/path#fragment", T("/path"));
	}

	/**
	 * Ensure matches the longer path.
	 */
	public void testMatchLongerStaticPath() {
		this.route("/path/longer", R("/path"), T("/path/longer"));
	}

	/**
	 * Ensure matches the longer POST path.
	 */
	public void testPostLongStaticPath() {
		this.route(HttpMethod.POST, "/path/longer", R(HttpMethod.POST, "/path"), T(HttpMethod.POST, "/path/longer"));
	}

	/**
	 * Ensure static route to path can ignore ending slash.
	 */
	public void testStaticPathMatchEndingSlash() {
		this.route("/path/", T("/path"));
	}

	/**
	 * Ensure can route with path parameter.
	 */
	public void testParamSuffix() {
		this.route("/path/value", T("/path/{param}", "param", "value"));
	}

	/**
	 * Ensure can POST with path parameter.
	 */
	public void testPostParamSuffix() {
		this.route(HttpMethod.POST, "/path/value", T(HttpMethod.POST, "/path/{param}", "param", "value"));
	}

	/**
	 * Ensure ignore ending / for param value.
	 */
	public void testIgnoreEndingSlashForParam() {
		this.route("/path/value/", T("/path/{param}", "param", "value"));
	}

	/**
	 * Ensure path parameter terminated by query string.
	 */
	public void testParamTermintedByQueryString() {
		this.route("/path/value?query=string", T("/path/{param}", "param", "value"));
	}

	/**
	 * Ensure POST path parameter terminated by query string.
	 */
	public void testPostParamTermintedByQueryString() {
		this.route(HttpMethod.POST, "/path/value?query=string", T(HttpMethod.POST, "/path/{param}", "param", "value"));
	}

	/**
	 * Ensure path parameter terminated by fragment. Should not occur, but included
	 * for completeness.
	 */
	public void testParamTermintedByFragment() {
		this.route("/path/value#fragment", T("/path/{param}", "param", "value"));
	}

	/**
	 * Prefix with parameter in the path.
	 */
	public void testParamPrefix() {
		this.route("/value/path", T("/{param}/path", "param", "value"));
	}

	/**
	 * Prefix with parameter in the POST path.
	 */
	public void testPostParamPrefix() {
		this.route(HttpMethod.POST, "/value/path", T(HttpMethod.POST, "/{param}/path", "param", "value"));
	}

	/**
	 * Ensure parameter need not be path segment (but can be mixed in with other
	 * string values).
	 */
	public void testMixInParameter() {
		this.route("/mix-value-in", T("/mix-{param}-in", "param", "value"));
	}

	/**
	 * Ensure can have multiple path parameters.
	 */
	public void testMultipleParameters() {
		this.route("/one-1-two-2/3", T("/one-{one}-two-{two}/{three}", "one", "1", "two", "2", "three", "3"));
	}

	/**
	 * Ensure match the more static path first.
	 */
	public void testMatchMoreStaticParameterPath() {
		this.route("/path/value-static", R("/path/{param}"), T("/path/{param}-static", "param", "value"));
	}

	/**
	 * Ensure parameter can fill the remaining path (with not matching static
	 * suffixes).
	 */
	public void testNotMatchStaticSuffixWithMultipleMethods() {
		this.route("/path", T("/{param}", "param", "path"), R(HttpMethod.POST, "/{param}+link"), R("/{param}+link"));
	}

	/**
	 * Ensure can match with static suffix.
	 */
	public void testMatchStaticSuffixWithMultipleMethods() {
		this.route("/path+link", R("/{param}"), R(HttpMethod.POST, "/{param}+link"),
				T("/{param}+link", "param", "path"));
	}

	/**
	 * Ensure can match different {@link HttpMethod} with static suffix.
	 */
	public void testMatchMethodStaticSuffixWithMultipleMethods() {
		this.route(HttpMethod.POST, "/path+link", R("/{param}"), T(HttpMethod.POST, "/{param}+link", "param", "path"),
				R("/{param}+link"));
	}

	/**
	 * <p>
	 * Ensure not greedy in matching values.
	 * <p>
	 * Note: static content can not be part of the parameter value.
	 */
	public void testNonGreedyMatchLeftToRight() {
		this.route("/path/value12static", R("/path/{param}2{another}"),
				T("/path/{param}1{another}", "param", "value", "another", "2static"));
	}

	/**
	 * <p>
	 * Ensure not greedy in matching POST values.
	 * <p>
	 * Note: static content can not be part of the parameter value.
	 */
	public void testPostNonGreedyMatchLeftToRight() {
		this.route(HttpMethod.POST, "/path/value12static", R(HttpMethod.POST, "/path/{param}2{another}"),
				T(HttpMethod.POST, "/path/{param}1{another}", "param", "value", "another", "2static"));
	}

	/**
	 * Ensure if back out down one route that parameters are not included for that
	 * route.
	 */
	public void testBackoutParameters() {
		this.route("/path/value12static/backout",
				R("/path/{param}1{two}/not/match/but/longer/static/match/so/first/route/checked"),
				T("/path/{param}2{second}/backout", "param", "value1", "second", "static"));
	}

	/**
	 * Ensure if back out down one route that parameters are not included for that
	 * POST route.
	 */
	public void testPostBackoutParameters() {
		this.route(HttpMethod.POST, "/path/value12static/backout",
				R(HttpMethod.POST, "/path/{param}1{two}/not/match/but/longer/static/match/so/first/route/checked"),
				T(HttpMethod.POST, "/path/{param}2{second}/backout", "param", "value1", "second", "static"));
	}

	/**
	 * <p>
	 * Ensure the time to determine there is no matching route is reasonable, when
	 * the path has many candidate values for each parameter.
	 * <p>
	 * Otherwise, a single request can occupy a thread for a very long time.
	 */
	public void testNoMatchWithManyCandidateParameterValues() {

		// Create path with many candidate values for each parameter (about 3.4KB)
		StringBuilder path = new StringBuilder("/orgs/o");
		for (int i = 0; i < 200; i++) {
			path.append("/repos/a/issues/a");
		}

		// Should determine quickly that not matched
		long startTime = System.currentTimeMillis();
		this.route(path.toString(), R("/orgs/{org}/repos/{repo}/issues/{n}/comments"));
		long routeTime = System.currentTimeMillis() - startTime;
		assertTrue("Took too long to determine no match (" + routeTime + " milliseconds)", routeTime < 1000);
	}

	/**
	 * Ensure the parameter value is decoded.
	 */
	public void testDecodeParameterValue() {
		this.route("/path/first%20value/second+value", T("/path/{one}/{two}", "one", "first value", "two", "second+value"));
	}

	/**
	 * Ensure the trailing slash is not part of the parameter value when followed
	 * by the query string (or fragment).
	 */
	public void testParameterWithTrailingSlashThenQuery() {
		this.route("/path/value/?query=1", T("/path/{param}", "param", "value"));
		this.route("/path/value/#fragment", T("/path/{param}", "param", "value"));
		this.route("/path/value?query=1", T("/path/{param}", "param", "value"));
		this.route("/path/value#fragment", T("/path/{param}", "param", "value"));
		this.route("/path/one/two/?query=1", T("/path/{one}/{two}", "one", "one", "two", "two"));
		this.route("/value/?query=1", T("/{param}", "param", "value"));
	}

	/**
	 * Ensure the parameter value is decoded as UTF-8.
	 */
	public void testDecodeUtf8ParameterValue() {
		this.route("/path/caf%C3%A9/%F0%9F%98%80", T("/path/{one}/{two}", "one", "caf\u00e9", "two", "\uD83D\uDE00"));
	}

	/**
	 * Ensure only the parameter values of the matched route are decoded. Invalid
	 * encoding in a candidate value, of a route not matched, is not a failure.
	 */
	public void testOnlyDecodeParameterValuesOfMatchedRoute() {
		this.route("/path/%zz/value", R("/path/{param}/not/matched"), T("/path/%zz/{param}", "param", "value"));
	}

	/**
	 * Ensure the rest of a long path is matched, after parameters that each match
	 * the one segment.
	 */
	public void testMatchWithManyCandidateParameterValues() {

		// Create path with many segments
		StringBuilder remaining = new StringBuilder("a");
		for (int i = 0; i < 199; i++) {
			remaining.append("/repos/a/issues/a");
		}
		remaining.append("/comments");

		// Parameters match the one segment (rest of path then takes remaining)
		this.route("/orgs/o/repos/a/issues/" + remaining,
				T("/orgs/{org}/repos/{repo}/issues/{rest+}", "org", "o", "repo", "a", "rest", remaining.toString()));
	}

	/**
	 * Ensure the parameter only matches within the one segment of the path.
	 */
	public void testParameterNotMatchAcrossSegments() {
		this.route("/user/1/orders/x", R("/user/{id}"));
	}

	/**
	 * Ensure the parameter does not match across segments to reach following static
	 * content.
	 */
	public void testParameterNotMatchAcrossSegmentsToStatic() {
		this.route("/a/b/c.png", R("/{filename}.png"));
		this.route("/path/a/b-static", R("/path/{param}-static"));
		this.route("/user/1/2/orders", R("/user/{id}/orders"));
	}

	/**
	 * Ensure the parameter matches the segment ignoring an ending slash.
	 */
	public void testParameterMatchSegmentWithEndingSlash() {
		this.route("/user/1/", T("/user/{id}", "id", "1"));
	}

	/**
	 * Ensure an encoded slash is part of the value (it does not separate segments).
	 */
	public void testParameterWithEncodedSlash() {
		this.route("/user/a%2Fb", T("/user/{id}", "id", "a/b"));
	}

	/**
	 * Ensure can match the rest of the path.
	 */
	public void testRestOfPath() {
		this.route("/files/a/b/c.txt", T("/files/{path+}", "path", "a/b/c.txt"));
	}

	/**
	 * Ensure rest of path may be the one segment.
	 */
	public void testRestOfPathOfOneSegment() {
		this.route("/files/a", T("/files/{path+}", "path", "a"));
	}

	/**
	 * Ensure rest of path does not include the query string.
	 */
	public void testRestOfPathWithQueryString() {
		this.route("/files/a/b?query=string", T("/files/{path+}", "path", "a/b"));
	}

	/**
	 * Ensure rest of path ignores the ending slash.
	 */
	public void testRestOfPathWithEndingSlash() {
		this.route("/files/a/b/", T("/files/{path+}", "path", "a/b"));
	}

	/**
	 * Ensure rest of path can follow a parameter.
	 */
	public void testRestOfPathAfterParameter() {
		this.route("/user/1/files/a/b", T("/user/{id}/files/{path+}", "id", "1", "path", "a/b"));
	}

	/**
	 * Ensure the parameter of the one segment is matched before the rest of path.
	 */
	public void testParameterMatchedBeforeRestOfPath() {
		this.route("/files/one", R("/files/{path+}"), T("/files/{name}", "name", "one"));
	}

	/**
	 * Ensure the rest of path is matched when further segments than the parameter.
	 */
	public void testRestOfPathMatchedWhenFurtherSegments() {
		this.route("/files/one/two", R("/files/{name}"), T("/files/{path+}", "path", "one/two"));
	}

	/**
	 * Ensure static route is matched before the rest of path.
	 */
	public void testStaticMatchedBeforeRestOfPath() {
		this.route("/files/one/two", R("/files/{path+}"), T("/files/one/two"));
	}

	/**
	 * Ensure the rest of path must be the end of the route.
	 */
	public void testRestOfPathMustEndRoute() {
		try {
			new WebRouterBuilder(this.getContextPath()).addRoute(HttpMethod.GET, "/files/{path+}/more", null);
			fail("Should not be successful");
		} catch (IllegalArgumentException ex) {
			assertEquals("Incorrect cause", "Rest of path parameter {path+} must be at the end of the path",
					ex.getMessage());
		}
	}

	/**
	 * Ensure can ignore prefix of path only (ignoring rest of path in match).
	 */
	public void testMatchingIgnoringRemaining() {
		this.route("/prefix/extra", T("/prefix{+}", "", "/extra"));
	}

	/**
	 * Ensure can match whole path.
	 */
	public void testMatchWholePath() {
		this.route("/path", T("{path+}", "path", "/path"));
	}

	/**
	 * Ensure can match whole path.
	 */
	public void testMatchWholePathButNotMatchMethod() {
		this.route(HttpMethod.POST, "/path", R(HttpMethod.GET, "{path+}"));
	}

	/**
	 * Ensure match the root path.
	 */
	public void testMatchRoot() {
		this.route("/", R("/path"), T("{path+}", "path", "/"));
	}

	/**
	 * Ensure can match no path.
	 */
	public void testMatchNoPath() {
		this.route("", T("{path+}", "path", ""));
	}

	/**
	 * Ensure can match by extension.
	 */
	public void testMatchExtension() {
		this.route("/image.png", T("/{filename}.png", "filename", "image"));
	}

	/**
	 * Ensure can match OPTIONS request on any path with application handling.
	 */
	public void testMatchOptions() {
		this.route(HttpMethod.OPTIONS, "/path", R(HttpMethod.GET, "/path"), R(HttpMethod.POST, "/{path}"),
				T(HttpMethod.OPTIONS, "{path+}", "path", "/path"));
	}

	/**
	 * Ensure HEAD is routed to the GET (when no specific handling of HEAD).
	 */
	public void testHeadRoutedToGet() {
		this.route(HttpMethod.HEAD, "/path/value", T(HttpMethod.GET, "/path/{param}", "param", "value"),
				R(HttpMethod.POST, "/path/{param}"));
	}

	/**
	 * Ensure specific handling of HEAD is used over the GET.
	 */
	public void testHeadRoutedToHead() {
		this.route(HttpMethod.HEAD, "/path", R(HttpMethod.GET, "/path"), T(HttpMethod.HEAD, "/path"));
	}

	/**
	 * Ensure HEAD is not allowed if no GET.
	 */
	public void testHeadNotAllowedWithoutGet() {
		MockServerHttpConnection connection = this.route(HttpMethod.HEAD, "/", Ti(HttpMethod.POST, "/"));
		MockHttpResponse response = connection.send(null);
		assertEquals("Should not allow HEAD", 405, response.getStatus().getStatusCode());
		assertEquals("Should indicate available methods", "OPTIONS, POST", response.getHeader("Allow").getValue());
	}

	/**
	 * Ensure OPTIONS provides the allowed methods (when no handling of OPTIONS).
	 */
	public void testOptionsProvidesAllowedMethods() {
		MockServerHttpConnection connection = this.route(HttpMethod.OPTIONS, "/", Ti("/"));
		MockHttpResponse response = connection.send(null);
		assertEquals("Should provide options", 204, response.getStatus().getStatusCode());
		assertEquals("Should indicate available methods", "GET, HEAD, OPTIONS", response.getHeader("Allow").getValue());
	}

	/**
	 * Ensure indicate that method not allowed.
	 */
	public void testMethodNotAllowed() {
		MockServerHttpConnection connection = this.route(HttpMethod.POST, "/", Ti("/"));
		MockHttpResponse response = connection.send(null);
		assertEquals("Should not allow POST", 405, response.getStatus().getStatusCode());
		assertEquals("Should indicate available methods", "GET, HEAD, OPTIONS", response.getHeader("Allow").getValue());
	}

	/**
	 * Ensure indicate method not allowed when matching with path parameter.
	 */
	public void testMethodNotAllowedWithPathParameter() {
		MockServerHttpConnection connection = this.route(HttpMethod.GET, "/value", Ti(HttpMethod.POST, "/{param}"));
		MockHttpResponse response = connection.send(null);
		assertEquals("Should not allow GET", 405, response.getStatus().getStatusCode());
		assertEquals("Should indicate available methods", "OPTIONS, POST", response.getHeader("Allow").getValue());
	}

	/**
	 * Ensure can create static path.
	 */
	public void testPathStatic() throws Exception {
		this.pathFactory("/path", null, "/path");
	}

	/**
	 * Ensure can create dynamic path containing path parameters.
	 */
	public void testPathDynamic() throws Exception {
		this.pathFactory("/{param}", new Values(), "/value");
	}

	/**
	 * Ensure can create path for rest of path.
	 */
	public void testPathRestOfPath() throws Exception {
		this.pathFactory("/files/{param+}", new Values(), "/files/value");
	}

	/**
	 * Ensure the parameter value is encoded, so that it stays the value of the
	 * parameter (not further path segments, query string, fragment, nor
	 * characters that may not be in a URL).
	 */
	public void testPathEncodesParameter() throws Exception {
		this.pathFactory("/{param}", new EncodeValues("a b/c?d=e#f%g+h\r\n\u00e9\uD83D\uDE00"),
				"/a%20b%2Fc%3Fd%3De%23f%25g%2Bh%0D%0A%C3%A9%F0%9F%98%80");
	}

	/**
	 * Ensure characters not requiring encoding are left as is.
	 */
	public void testPathNotEncodeUnreserved() throws Exception {
		this.pathFactory("/{param}", new EncodeValues("AZaz09-._~"), "/AZaz09-._~");
	}

	/**
	 * Ensure the rest of path parameter keeps its segments, with each segment
	 * encoded.
	 */
	public void testPathEncodesRestOfPath() throws Exception {
		this.pathFactory("/files/{param+}", new EncodeValues("dir one/file?.txt"), "/files/dir%20one/file%3F.txt");
	}

	/**
	 * Ensure the created path routes back to the same parameter value.
	 */
	public void testPathRoutesToSameParameter() throws Exception {
		final String value = "a b/c?d=e#f%g+h\u00e9";

		// Create the path
		WebRouterBuilder builder = new WebRouterBuilder(null);
		HttpPathFactory<EncodeValues> factory = builder.addRoute(HttpMethod.GET, "/path/{param}", null)
				.createHttpPathFactory(EncodeValues.class);
		String path = factory.createApplicationClientPath(new EncodeValues(value));

		// Should route with the same value
		this.route(path, T("/path/{param}", "param", value));
	}

	/**
	 * Ensure can create path with sub properties.
	 */
	public void testPathSubProperty() throws Exception {
		this.pathFactory("/{subValue.value}", new Values(), "/sub");
	}

	/**
	 * Ensure can create path with multiple parameters.
	 */
	public void testPathMultipleParameters() throws Exception {
		this.pathFactory("/test-{subValue.value}-another/property-{param}", new Values(),
				"/test-sub-another/property-value");
	}

	/**
	 * Ensure notified path parameters.
	 */
	public void testPathMissingParameter() throws Exception {
		try {
			this.pathFactory("/{missing}", null, null);
		} catch (HttpException ex) {
			assertEquals("Incorrect cause",
					"For path '/{missing}', no property 'missing' on object " + Object.class.getName(), ex.getEntity());
		}
	}

	/**
	 * Ensure notified path parameters.
	 */
	public void testPathMissingSomeParameters() throws Exception {
		try {
			this.pathFactory("/{param}/{missing}", new Values(), null);
		} catch (HttpException ex) {
			assertEquals("Incorrect cause",
					"For path '/{param}/{missing}', no property 'missing' on object " + Values.class.getName(),
					ex.getEntity());
		}
	}

	public static class Values {
		public String getParam() {
			return "value";
		}

		public SubValues getSubValue() {
			return new SubValues();
		}
	}

	public static class EncodeValues {

		private final String param;

		public EncodeValues(String param) {
			this.param = param;
		}

		public String getParam() {
			return this.param;
		}
	}

	public static class SubValues {
		public String getValue() {
			return "sub";
		}
	}

	@Override
	@SuppressWarnings("unchecked")
	protected void setUp() throws Exception {
		managedFunctionContext = this.createMock(ManagedFunctionContext.class);
	}

	@SuppressWarnings("unchecked")
	public <T> void pathFactory(String routePath, T values, String expectedPath) throws Exception {

		// Create the builder and build route
		WebRouterBuilder builder = new WebRouterBuilder(this.getContextPath());
		HttpInputPath inputPath = builder.addRoute(HttpMethod.GET, routePath, null);

		// Create the path factory
		HttpPathFactory<T> httpPathFactory = inputPath
				.createHttpPathFactory((Class<T>) ((values == null) ? Object.class : values.getClass()));
		String path = httpPathFactory.createApplicationClientPath(values);

		// Validate the expected path
		String contextPath = this.getContextPath();
		if (contextPath != null) {
			expectedPath = contextPath + expectedPath;
		}
		assertEquals("Incorrect path", expectedPath, path);
	}

	public MockServerHttpConnection route(String path, MockWebRoute... routes) {
		return this.route(HttpMethod.GET, path, routes);
	}

	public MockServerHttpConnection route(HttpMethod method, String path, MockWebRoute... routes) {

		// Determine if should be handled
		boolean isHandled = false;
		for (MockWebRoute route : routes) {
			if (route.isHandler) {
				assertFalse("Invalid test. Should only have one handling route", isHandled);
				isHandled = true;
			}
		}

		// Build the web router (from routes)
		String contextPath = this.getContextPath();
		WebRouterBuilder builder = new WebRouterBuilder(contextPath);
		for (MockWebRoute route : routes) {
			HttpInputPath inputPath = builder.addRoute(route.method, route.path, route);
			boolean isParameter = route.path.contains("{");
			assertEquals("Route " + route.path + " incorrect indication of path parameters", isParameter,
					inputPath.isPathParameters());
		}
		WebRouter router = builder.build();

		// Undertake the route
		if (contextPath != null) {
			path = contextPath + path;
		}
		MockHttpRequestBuilder request = MockHttpServer.mockRequest(path).method(method);
		MockServerHttpConnection connection = MockHttpServer.mockConnection(request);
		WebServicer servicer = router.getWebServicer(connection, managedFunctionContext);

		// Attempt to service
		boolean isServiced;
		try {
			servicer.service(connection);
			isServiced = true;
		} catch (NotFoundHttpException ex) {
			isServiced = false;
		}

		// Determine if appropriately serviced
		assertEquals("Invalid servicing", isHandled, isServiced);

		// Ensure not handle incorrectly
		for (MockWebRoute route : routes) {
			assertEquals("Invalid route handling of path " + route.path, route.isHandler, route.isInvoked);
		}

		// Return the connection
		return connection;
	}

	private static MockWebRoute R(String path) {
		return new MockWebRoute(HttpMethod.GET, path, false);
	}

	private static MockWebRoute R(HttpMethod method, String path) {
		return new MockWebRoute(method, path, false);
	}

	private static MockWebRoute T(String path, String... pathArgumentNameValuePairs) {
		return new MockWebRoute(HttpMethod.GET, path, true, pathArgumentNameValuePairs);
	}

	private static MockWebRoute T(HttpMethod method, String path, String... pathArgumentNameValuePairs) {
		return new MockWebRoute(method, path, true, pathArgumentNameValuePairs);
	}

	private static MockWebRoute Ti(String path) {
		MockWebRoute route = T(path);
		route.isInvoked = true; // target but issue so not serviced
		return route;
	}

	private static MockWebRoute Ti(HttpMethod method, String path) {
		MockWebRoute route = T(method, path);
		route.isInvoked = true; // target but issue so not serviced
		return route;
	}

	private static class MockWebRoute implements WebRouteHandler {

		private final HttpMethod method;

		private final String path;

		private final boolean isHandler;

		private boolean isInvoked = false;

		private final String[] pathArgumentNameValuePairs;

		private MockWebRoute(HttpMethod method, String path, boolean isHandler, String... pathArgumentNameValuePairs) {
			this.method = method;
			this.path = path;
			this.isHandler = isHandler;
			this.pathArgumentNameValuePairs = pathArgumentNameValuePairs;
		}

		/*
		 * ============== WebRouteHandler ======================
		 */

		@Override
		public void handle(HttpArgument pathArguments, ServerHttpConnection connection,
				ManagedFunctionContext<?, Indexed> context) {

			// Ensure should be handling route
			assertTrue("Should not handle route (" + this.path + ")", this.isHandler);
			this.isInvoked = true;

			// Validate the path arguments
			for (int i = 0; i < this.pathArgumentNameValuePairs.length; i += 2) {
				String expectedName = this.pathArgumentNameValuePairs[i];
				String expectedValue = this.pathArgumentNameValuePairs[i + 1];
				assertNotNull("Invalid number of path arguments (expecting " + expectedName + ")", pathArguments);
				assertEquals("Incorrect argument name", expectedName, pathArguments.name);
				assertEquals("Incorrect argument value", expectedValue, pathArguments.value);

				// Set up for next argument
				pathArguments = pathArguments.next;
			}
			assertNull("Should be no further path arguments", pathArguments);

			// Ensure correct context
			assertEquals("Incorrect context", managedFunctionContext, context);
		}
	}

}
