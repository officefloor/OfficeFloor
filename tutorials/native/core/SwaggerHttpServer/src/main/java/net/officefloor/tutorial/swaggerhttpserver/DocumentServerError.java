package net.officefloor.tutorial.swaggerhttpserver;

import io.swagger.v3.oas.models.responses.ApiResponse;
import net.officefloor.frame.api.source.ServiceContext;
import net.officefloor.web.openapi.operation.OpenApiOperationBuilder;
import net.officefloor.web.openapi.operation.OpenApiOperationContext;
import net.officefloor.web.openapi.operation.OpenApiOperationExtension;
import net.officefloor.web.openapi.operation.OpenApiOperationExtensionServiceFactory;
import net.officefloor.web.openapi.operation.OpenApiOperationFunctionContext;

/**
 * Documents that any endpoint may respond with a server error.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class DocumentServerError implements OpenApiOperationExtensionServiceFactory, OpenApiOperationExtension {

	@Override
	public OpenApiOperationExtension createService(ServiceContext context) {
		return this;
	}

	@Override
	public OpenApiOperationBuilder createBuilder(OpenApiOperationContext context) {
		return new OpenApiOperationBuilder() {

			@Override
			public void buildInManagedFunction(OpenApiOperationFunctionContext function) {
				// Called for each function of the endpoint
			}

			@Override
			public void buildComplete(OpenApiOperationContext endpoint) {
				// Called once all functions of the endpoint are included
				endpoint.getOperation().getResponses().addApiResponse("500",
						new ApiResponse().description("Server error"));
			}
		};
	}
}
// END SNIPPET: tutorial
