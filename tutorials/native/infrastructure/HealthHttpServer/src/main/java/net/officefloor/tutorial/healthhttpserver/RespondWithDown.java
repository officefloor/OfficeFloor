package net.officefloor.tutorial.healthhttpserver;

import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.web.HttpResponse;
import net.officefloor.web.ObjectResponse;

/**
 * Responds that the application is down.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class RespondWithDown {

	public void respond(@Parameter SQLException failure, Logger logger,
			@HttpResponse(status = 503) ObjectResponse<Health> response) {
		logger.log(Level.WARNING, "Database is not ready", failure);
		response.send(new Health("DOWN"));
	}
}
// END SNIPPET: tutorial
