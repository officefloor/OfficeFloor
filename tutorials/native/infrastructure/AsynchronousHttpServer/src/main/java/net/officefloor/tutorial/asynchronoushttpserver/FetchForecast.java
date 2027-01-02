package net.officefloor.tutorial.asynchronoushttpserver;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.Duration;

import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.plugin.clazz.Property;
import net.officefloor.plugin.variable.Out;
import net.officefloor.web.HttpPathParameter;

/**
 * Fetches the forecast from the other service.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class FetchForecast {

	private static final HttpClient CLIENT = HttpClient.newHttpClient();

	public void fetch(@HttpPathParameter("city") String city, @Property("forecast.url") String url,
			AsynchronousFlow async, Out<String> forecast) throws ForecastUnavailableException {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url + "/" + city)).timeout(Duration.ofSeconds(5))
				.build();
		CLIENT.sendAsync(request, BodyHandlers.ofString()).whenComplete((response, failure) -> async.complete(() -> {
			if ((failure != null) || (response.statusCode() != 200)) {
				throw new ForecastUnavailableException();
			}
			forecast.set(response.body());
		}));
	}
}
// END SNIPPET: tutorial
