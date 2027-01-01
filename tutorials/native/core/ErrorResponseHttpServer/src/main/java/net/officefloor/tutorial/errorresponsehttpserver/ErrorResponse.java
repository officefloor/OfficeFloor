package net.officefloor.tutorial.errorresponsehttpserver;

/**
 * Response for every error.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public record ErrorResponse(String error) {
}
// END SNIPPET: tutorial
