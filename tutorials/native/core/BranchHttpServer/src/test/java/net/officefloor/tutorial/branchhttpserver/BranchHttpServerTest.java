package net.officefloor.tutorial.branchhttpserver;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.HttpMethod;
import net.officefloor.woof.mock.MockWoofServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

/**
 * Tests the branch tutorial.
 * 
 * @author Daniel Sagenschneider
 */
public class BranchHttpServerTest {

	// START SNIPPET: tutorial
	@RegisterExtension
	public final MockWoofServerExtension server = new MockWoofServerExtension();

	@Test
	public void approved() {
		this.order(3, 200, new OrderResponse("APPROVED", "Costs $15"));
	}

	@Test
	public void review() {
		this.order(101, 200, new OrderResponse("REVIEW", "More than 100 ordered"));
	}

	@Test
	public void rejected() {
		this.order(0, 422, new OrderResponse("REJECTED", "Quantity must be at least 1"));
	}

	private void order(int quantity, int status, OrderResponse expected) {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/orders", new Order("pen", quantity)))
				.assertJson(status, expected);
	}
	// END SNIPPET: tutorial

	// START SNIPPET: callback
	@Test
	public void paid() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/payments", new Order("pen", 3)))
				.assertJson(200, new OrderResponse("PLACED", "3 of pen"));
	}

	@Test
	public void declined() {
		this.server.send(MockWoofServer.mockJsonRequest(HttpMethod.POST, "/payments", new Order("pen", 11)))
				.assertJson(402, new OrderResponse("DECLINED", "Please use another card"));
	}
	// END SNIPPET: callback

	// START SNIPPET: unit
	@Test
	public void decision() {
		List<String> taken = new ArrayList<>();
		new CheckOrder().check(new Order("pen", 500), () -> taken.add("approved"),
				(reason) -> taken.add("review"), (reason) -> taken.add("rejected"));
		assertEquals(List.of("review"), taken);
	}
	// END SNIPPET: unit

}
