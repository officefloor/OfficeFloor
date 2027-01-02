package net.officefloor.tutorial.healthhttpserver;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.flyway.test.FlywayEnableCleanExtension;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the health check tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class HealthHttpServerTest {

	public final @RegisterExtension FlywayEnableCleanExtension enableClean = new FlywayEnableCleanExtension();

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	private @BeforeEach void setup(Flyway flyway) {
		flyway.clean();
		flyway.migrate();
	}

	@Test
	public void up() {
		this.assertHealth("/health/live", 200, "UP");
		this.assertHealth("/health/ready", 200, "UP");
	}

	@Test
	public void databaseDown(Flyway flyway) {
		flyway.clean(); // removes the tables
		this.assertHealth("/health/live", 200, "UP");
		this.assertHealth("/health/ready", 503, "DOWN");
	}

	private void assertHealth(String path, int status, String health) {
		this.server.send(MockWoofServer.mockRequest(path)).assertJson(status, new Health(health));
	}
	// END SNIPPET: tutorial

}
