package net.officefloor.tutorial.asynchronoushttpserver;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the forecast is not available.
 * 
 * @author Daniel Sagenschneider
 */
public class HandleForecastUnavailable {

	public void handle(@Parameter ForecastUnavailableException exception,
			@HttpResponse(status = 503) ObjectResponse<String> response) {
		response.send("Forecast is not available");
	}
}
