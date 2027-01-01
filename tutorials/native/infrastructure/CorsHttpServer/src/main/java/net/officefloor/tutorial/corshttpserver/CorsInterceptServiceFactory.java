package net.officefloor.tutorial.corshttpserver;

import net.officefloor.frame.api.source.ServiceContext;
import net.officefloor.web.build.WebInterceptServiceFactory;

/**
 * Registers the {@link CorsIntercept}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CorsInterceptServiceFactory implements WebInterceptServiceFactory {

	@Override
	public Class<?> createService(ServiceContext context) throws Throwable {
		return CorsIntercept.class;
	}
}
// END SNIPPET: tutorial
