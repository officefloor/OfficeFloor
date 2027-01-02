package net.officefloor.tutorial.backgroundhttpserver;

import java.time.Duration;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.tutorial.backgroundhttpserver.BackgroundHttpServerTest.Vouchers;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the background tutorial, with the clean up each tenth of a second.
 * 
 * @author Daniel Sagenschneider
 */
public class RegularCleanUpTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension()
			.property("schedule.procedure.interval.milliseconds", "100");

	@Test
	public void runsRegularly(DataSource dataSource) throws Exception {
		Vouchers.clear(dataSource);
		for (int i = 0; i < 3; i++) {
			Vouchers.add(dataSource, "OLD", Duration.ofMinutes(-1));
			Vouchers.waitFor(dataSource, List.of()); // deleted by itself
		}
	}
	// END SNIPPET: tutorial

}
