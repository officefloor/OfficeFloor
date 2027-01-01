package net.officefloor.tutorial.asynchronoushttpserver;

import net.officefloor.plugin.variable.Val;
import net.officefloor.web.ObjectResponse;

/**
 * Responds with the forecast.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithForecast {

	public void respond(@Val String forecast, ObjectResponse<String> response) {
		response.send(forecast);
	}
}
// END SNIPPET: tutorial
