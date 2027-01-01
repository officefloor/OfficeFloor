package net.officefloor.tutorial.asynchronoushttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import com.sun.net.httpserver.HttpServer;

import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the asynchronous tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class AsynchronousHttpServerTest {

	private static final int REQUESTS = 20;

	private static final CountDownLatch allSent = new CountDownLatch(1);

	private static ExecutorService executor;

	private static HttpServer forecastService;

	private static @BeforeAll void startForecastService() throws Exception {
		executor = Executors.newCachedThreadPool();
		forecastService = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
		forecastService.setExecutor(executor);
		forecastService.createContext("/", (exchange) -> {
			String city = exchange.getRequestURI().getPath().substring(1);
			try {
				if ("slow".equals(city)) {
					allSent.await(10, TimeUnit.SECONDS);
				}
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			byte[] forecast = ("Sunny in " + city).getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders("nowhere".equals(city) ? 404 : 200, forecast.length);
			exchange.getResponseBody().write(forecast);
			exchange.close();
		});
		forecastService.start();
	}

	private static @AfterAll void stopForecastService() {
		forecastService.stop(0);
		executor.shutdown();
	}

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension().property(
			"fetch.procedure.forecast.url", "http://localhost:" + forecastService.getAddress().getPort());

	@Test
	public void forecast() {
		this.server.send(MockWoofServer.mockRequest("/forecast/Perth")).assertJson(200, "Sunny in Perth");
	}

	@Test
	public void unavailable() {
		this.server.send(MockWoofServer.mockRequest("/forecast/nowhere")).assertJson(503, "Forecast is not available");
	}
	// END SNIPPET: tutorial

	// START SNIPPET: threads
	@Test
	public void threadNotHeld() throws Exception {
		CountDownLatch responses = new CountDownLatch(REQUESTS);
		for (int i = 0; i < REQUESTS; i++) {
			this.server.send(MockWoofServer.mockRequest("/forecast/slow"), (response) -> responses.countDown());
		}
		assertEquals(REQUESTS, responses.getCount(), "No response, as forecast service is waiting");
		allSent.countDown(); // forecast service now responds
		assertTrue(responses.await(10, TimeUnit.SECONDS), "Should respond to all requests");
	}
	// END SNIPPET: threads

}
