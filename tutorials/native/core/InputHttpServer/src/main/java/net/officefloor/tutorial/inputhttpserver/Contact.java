package net.officefloor.tutorial.inputhttpserver;

import java.io.Serializable;

import lombok.Data;
import net.officefloor.web.HttpParameters;

/**
 * Form for a user to contact us.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
@HttpParameters
@Data
public class Contact implements Serializable {
	private static final long serialVersionUID = 1L;

	private String email;

	private String message;
}
// END SNIPPET: tutorial
