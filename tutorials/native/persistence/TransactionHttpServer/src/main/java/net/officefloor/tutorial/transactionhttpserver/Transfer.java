package net.officefloor.tutorial.transactionhttpserver;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.officefloor.web.HttpObject;

/**
 * Request to transfer money between accounts.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpObject
@Data
@AllArgsConstructor
@NoArgsConstructor
public class Transfer {

	private String from;

	private String pin;

	private String to;

	private int amount;
}
// END SNIPPET: tutorial
