package net.officefloor.tutorial.governancehttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the governance tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class GovernanceHttpServerTest {

	private static final Logger LOGGER = Logger.getLogger("audit");

	private final List<String> audit = new CopyOnWriteArrayList<>();

	private final Handler handler = new Handler() {
		@Override
		public void publish(LogRecord record) {
			GovernanceHttpServerTest.this.audit.add(record.getMessage());
		}

		@Override
		public void flush() {
		}

		@Override
		public void close() {
		}
	};

	private @BeforeEach void listen() {
		LOGGER.addHandler(this.handler);
	}

	private @AfterEach void stopListening() {
		LOGGER.removeHandler(this.handler);
	}

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void changed() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.PUT, "/prices", new Price("pen", 3)))
				.assertJson(200, new Price("pen", 3));
		assertEquals(List.of("CHANGED pen to $3"), this.audit);
	}

	@Test
	public void refused() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.PUT, "/prices", new Price("pen", 0)))
				.assertJson(400, "Price is too low");
		assertEquals(List.of("REFUSED pen to $0"), this.audit);
	}
	// END SNIPPET: tutorial

}
