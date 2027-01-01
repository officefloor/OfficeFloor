package net.officefloor.tutorial.swaggerhttpserver;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.models.info.Info;
import net.officefloor.frame.api.source.ServiceContext;
import net.officefloor.web.openapi.operation.OpenApiOperationBuilder;
import net.officefloor.web.openapi.operation.OpenApiOperationContext;
import net.officefloor.web.openapi.operation.OpenApiOperationExtension;
import net.officefloor.web.openapi.operation.OpenApiOperationExtensionServiceFactory;
import net.officefloor.web.openapi.operation.OpenApiOperationFunctionContext;

/**
 * Adds the title of the application, and the description of each operation.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class DescribeOperations implements OpenApiOperationExtensionServiceFactory, OpenApiOperationExtension {

	@Override
	public OpenApiOperationExtension createService(ServiceContext context) {
		return this;
	}

	@Override
	public OpenApiOperationBuilder createBuilder(OpenApiOperationContext context) {
		context.getOpenApi().setInfo(new Info().title("Messages").version("1.0"));
		return new OpenApiOperationBuilder() {

			@Override
			public void buildInManagedFunction(OpenApiOperationFunctionContext function) {
				// Called for each function of the endpoint
				Operation operation = function.getManagedFunction().getManagedFunctionType()
						.getAnnotation(Operation.class);
				if (operation != null) {
					function.getOperation().summary(operation.summary()).description(operation.description());
				}
			}

			@Override
			public void buildComplete(OpenApiOperationContext endpoint) {
				// Called once all functions of the endpoint are included
			}
		};
	}
}
// END SNIPPET: tutorial
