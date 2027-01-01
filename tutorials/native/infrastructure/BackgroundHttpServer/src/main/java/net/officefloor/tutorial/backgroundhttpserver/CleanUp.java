package net.officefloor.tutorial.backgroundhttpserver;

import java.time.Instant;

/**
 * Result of a clean up.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public record CleanUp(Instant time, int deleted) {
}
// END SNIPPET: tutorial
