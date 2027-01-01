package net.officefloor.tutorial.qualifierhttpserver;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the qualifier tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class QualifierHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void qualifyField() {
		this.server.send(MockWoofServer.mockRequest("/purchases")).assertJson(200,
				new Purchases(List.of("pen", "ink"), List.of("quill")));
	}

	@Test
	public void qualifyParameter() {
		this.server.send(MockWoofServer.mockRequest("/databases")).assertJson(200, List.of("SHOPDB", "ARCHIVEDB"));
	}
	// END SNIPPET: tutorial

}
