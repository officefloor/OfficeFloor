package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.frame.api.function.FlowCallback;
import net.officefloor.plugin.section.clazz.Flow;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Places the {@link Order} once it is paid.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class PlaceOrder {

	@FunctionalInterface
	public interface Payment {
		void take(Order order, FlowCallback callback);
	}

	public void place(Order order, @Flow("payment") Payment payment, ObjectResponse<OrderResponse> placed,
			@HttpResponse(status = 402) ObjectResponse<OrderResponse> declined) {
		payment.take(order, (failure) -> {
			if (failure == null) {
				placed.send(new OrderResponse("PLACED", order.quantity() + " of " + order.product()));
			} else if (failure instanceof PaymentDeclinedException) {
				declined.send(new OrderResponse("DECLINED", "Please use another card"));
			} else {
				throw failure; // not expected, so handle as if thrown by this function
			}
		});
	}
}
// END SNIPPET: tutorial
