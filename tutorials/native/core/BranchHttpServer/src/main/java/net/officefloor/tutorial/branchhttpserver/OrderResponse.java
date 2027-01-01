package net.officefloor.tutorial.branchhttpserver;

/**
 * Response to the {@link Order}.
 * 
 * @author Daniel Sagenschneider
 */
public record OrderResponse(String status, String message) {
}
