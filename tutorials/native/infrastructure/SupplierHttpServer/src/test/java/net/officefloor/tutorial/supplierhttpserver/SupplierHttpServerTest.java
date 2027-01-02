package net.officefloor.tutorial.supplierhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the supplier tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class SupplierHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void injectSuppliedObjects() {
		this.server.send(MockWoofServer.mockRequest("/convert/USD/10")).assertJson(200, "10 AUD is 5.00 USD");
		this.server.send(MockWoofServer.mockRequest("/convert/NZD/10")).assertJson(200, "10 AUD is 11.00 NZD");
	}
	// END SNIPPET: tutorial

	// START SNIPPET: close
	@Test
	public void closeLibrary() throws Exception {
		int open = CurrencyLibrary.OPEN.get();
		try (MockWoofServer another = MockWoofServer.open()) {
			assertEquals(open + 1, CurrencyLibrary.OPEN.get(), "Should be one library for the application");
		}
		assertEquals(open, CurrencyLibrary.OPEN.get(), "Should be closed with the application");
	}
	// END SNIPPET: close

}
