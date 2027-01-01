package net.officefloor.tutorial.governancehttpserver;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import net.officefloor.plugin.governance.clazz.Disregard;
import net.officefloor.plugin.governance.clazz.Enforce;
import net.officefloor.plugin.governance.clazz.Govern;

/**
 * Audits the changes.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class AuditGovernance {

	private static final Logger LOGGER = Logger.getLogger("audit");

	private final List<Auditable> audited = new ArrayList<>();

	@Govern
	public void govern(Auditable auditable) {
		this.audited.add(auditable);
	}

	@Enforce
	public void enforce() {
		this.log("CHANGED");
	}

	@Disregard
	public void disregard() {
		this.log("REFUSED");
	}

	private void log(String outcome) {
		for (Auditable auditable : this.audited) {
			auditable.getChanges().forEach((change) -> LOGGER.info(outcome + " " + change));
		}
	}
}
// END SNIPPET: tutorial
