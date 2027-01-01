package net.officefloor.tutorial.crudhttpserver;

import net.officefloor.web.HttpObject;

/**
 * Request body to create or update a {@link Book}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpObject
public record BookRequest(String title, String author) {
}
// END SNIPPET: tutorial
