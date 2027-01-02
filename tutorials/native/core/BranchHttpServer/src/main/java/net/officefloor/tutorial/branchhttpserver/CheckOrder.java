package net.officefloor.tutorial.branchhttpserver;

import net.officefloor.plugin.section.clazz.Flow;

/**
 * Decides what happens to the {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CheckOrder {

	@FunctionalInterface
	public interface Approved {
		void approve();
	}

	@FunctionalInterface
	public interface Review {
		void review(String reason);
	}

	@FunctionalInterface
	public interface Rejected {
		void reject(String reason);
	}

	public void check(Order order, @Flow("approved") Approved approved, @Flow("review") Review review,
			@Flow("rejected") Rejected rejected) {
		if (order.quantity() <= 0) {
			rejected.reject("Quantity must be at least 1");
		} else if (order.quantity() > 100) {
			review.review("More than 100 ordered");
		} else {
			approved.approve();
		}
	}
}
// END SNIPPET: tutorial
