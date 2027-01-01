package net.officefloor.tutorial.governancehttpserver;

import java.util.List;

/**
 * Provides its changes to be audited.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public interface Auditable {

	List<String> getChanges();
}
// END SNIPPET: tutorial
