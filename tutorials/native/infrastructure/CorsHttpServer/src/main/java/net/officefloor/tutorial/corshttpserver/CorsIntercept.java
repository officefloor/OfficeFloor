package net.officefloor.tutorial.corshttpserver;

import java.io.IOException;
import java.util.Set;

import net.officefloor.plugin.clazz.FlowInterface;
import net.officefloor.server.http.HttpHeader;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.HttpResponse;
import net.officefloor.server.http.HttpResponseHeaders;
import net.officefloor.server.http.HttpStatus;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * Intercepts every request to provide the CORS headers.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CorsIntercept {

	private static final Set<String> ALLOWED_ORIGINS = Set.of("https://app.example.com");

	@FlowInterface
	public interface Flows {
		void service();
	}

	public void intercept(ServerHttpConnection connection, Flows flows) throws IOException {
		HttpHeader origin = connection.getRequest().getHeaders().getHeader("Origin");
		if ((origin == null) || !ALLOWED_ORIGINS.contains(origin.getValue())) {
			flows.service(); // no CORS headers, so browser does not share response
			return;
		}

		HttpResponse response = connection.getResponse();
		HttpResponseHeaders headers = response.getHeaders();
		headers.addHeader("Access-Control-Allow-Origin", origin.getValue());
		headers.addHeader("Vary", "Origin");

		boolean isPreflight = connection.getRequest().getMethod().equals(HttpMethod.OPTIONS)
				&& (connection.getRequest().getHeaders().getHeader("Access-Control-Request-Method") != null);
		if (isPreflight) {
			headers.addHeader("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE");
			headers.addHeader("Access-Control-Allow-Headers", "Content-Type, Authorization");
			headers.addHeader("Access-Control-Max-Age", "3600");
			response.setStatus(HttpStatus.NO_CONTENT);
			return; // respond without servicing
		}

		flows.service();
	}
}
// END SNIPPET: tutorial
