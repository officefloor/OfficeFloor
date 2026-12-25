/*-
 * #%L
 * Web REST
 * %%
 * Copyright (C) 2005 - 2026 Daniel Sagenschneider
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

package net.officefloor.web.rest;

import tools.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.compile.spi.officefloor.ExternalServiceInput;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.test.Closure;
import net.officefloor.plugin.section.clazz.ClassSectionSource;
import net.officefloor.plugin.section.clazz.Next;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.ServerHttpConnection;
import net.officefloor.server.http.impl.ProcessAwareServerHttpConnectionManagedObject;
import net.officefloor.server.http.mock.MockHttpResponse;
import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.web.HttpPathParameter;
import net.officefloor.web.HttpQueryParameter;
import net.officefloor.web.ObjectResponse;
import net.officefloor.web.build.WebArchitect;
import net.officefloor.web.compile.WebCompileOfficeFloor;
import net.officefloor.web.json.JacksonHttpObjectResponderFactory;
import net.officefloor.web.rest.build.MomentoKey;
import net.officefloor.web.rest.build.RestArchitect;
import net.officefloor.web.rest.build.RestConfiguration;
import net.officefloor.web.rest.build.RestEmployer;
import net.officefloor.web.rest.build.RestEndpoint;
import net.officefloor.web.rest.build.RestMethod;
import net.officefloor.web.rest.build.RestPathContext;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

public class RestTest {

    @Test
    public void rootGet() throws Exception {
        this.doTest(HttpMethod.GET, "/", "officefloor/rest/index.GET.yaml", this.validateRootGet());
    }

    private Consumer<MockHttpServer> validateRootGet() {
        return (server) -> server.send(MockHttpServer.mockRequest("/")).assertJson(200, "GET");
    }

    public static class GetProcedure {
        public void service(ObjectResponse<String> response) {
            response.send("GET");
        }
    }

    @Test
    public void pathGet() throws Exception {
        this.doTest(HttpMethod.GET, "/path", "officefloor/rest/path.GET.yaml", this.validatePathGet());
    }

    private Consumer<MockHttpServer> validatePathGet() {
        return (server) -> server.send(MockHttpServer.mockRequest("/path")).assertJson(200, "GET");
    }

    @Test
    public void pathParameterGet() throws Exception {
        this.doTest(HttpMethod.GET, "/{id}", "officefloor/rest/{id}.GET.yaml", this.validatePathParameterGet());
    }

    private Consumer<MockHttpServer> validatePathParameterGet() {
        return (server) -> server.send(MockHttpServer.mockRequest("/1")).assertJson(200, "1");
    }

    public static class PathParameterProcedure {
        public void service(@HttpPathParameter("id") String id, ObjectResponse<String> response) {
            response.send(id);
        }
    }

    @Test
    public void queryParameterGet() throws Exception {
        this.doTest(HttpMethod.GET, "/query", "officefloor/rest/query.GET.yaml", this.validateQueryParameterGet());
    }

    private Consumer<MockHttpServer> validateQueryParameterGet() {
        return (server) -> server.send(MockHttpServer.mockRequest("/query?name=value")).assertJson(200, "value");
    }

    public static class QueryParameterProcedure {
        public void service(@HttpQueryParameter("name") String name, ObjectResponse<String> response) {
            response.send(name);
        }
    }

    @Test
    public void secure() throws Exception {
        this.doTest(HttpMethod.GET, "/secure", "officefloor/rest/secure.GET.yaml", this.validateSecureGet());
    }

    public Consumer<MockHttpServer> validateSecureGet() {
        return (server) -> {
            server.send(MockHttpServer.mockRequest("/secure")).assertResponse(307, "");
            server.send(MockHttpServer.mockRequest("/secure").secure(true)).assertResponse(200, "SECURE");
        };
    }

    public static class SecureProcedure {
        public void service(ServerHttpConnection connection) throws Exception {
            connection.getResponse().getEntityWriter().write(connection.isSecure() ? "SECURE" : "unsecure");
        }
    }

    /**
     * Misspelt composition key (<code>secur</code>) must not be dropped, leaving the method not secure.
     */
    @Test
    public void unknownCompositionKey() {
        AssertionError failure = assertThrows(AssertionError.class, () -> this.doTest(HttpMethod.GET, "/unknown",
                "officefloor/invalid/unknown.GET.yaml", (server) -> fail("Should not compile")));
        assertTrue(failure.getMessage().contains("Unknown composition configuration \"secur\""), "Incorrect failure: " + failure.getMessage());
    }

    @Test
    public void secureDirectory() throws Exception {
        this.doTest(HttpMethod.GET, "/secure/secure", "officefloor/rest/secure.GET.yaml", this.validateSecureDirectoryGet());
    }

    public Consumer<MockHttpServer> validateSecureDirectoryGet() {
        return (server) -> {
            server.send(MockHttpServer.mockRequest("/secure/secure")).assertResponse(307, "");
            server.send(MockHttpServer.mockRequest("/secure/secure").secure(true)).assertResponse(200, "SECURE");
        };
    }

    @Test
    public void additionalEndpointConfiguration() throws Exception {
        this.doTest((restArchitect, properties) -> {

            // Configuration
            final TestConfiguration configuration = new TestConfiguration("Matt", 48);

            // Configure decorating
            MomentoKey<TestConfiguration> momentoKey = restArchitect.addRestMethodDecorator((context) -> {
                RestPathContext endpoint = context.getPath();
                TestConfiguration config = endpoint.getConfiguration("test", TestConfiguration.class);
                assertSame(configuration, config, "Incorrect configuration");
                context.setMomento(config);
            });

            // Configure endpoint
            RestEndpoint endpoint = restArchitect.addRestService(false, HttpMethod.GET, "/additionalConfiguration",
                    "officefloor/rest/additionalConfiguration.GET.yaml", properties,
                    new RestConfiguration() {
                        @Override
                        public <T> T getConfiguration(String itemName, Class<T> type) {
                            if ("secure".equals(itemName)) {
                                return null; // no HTTPS configuration
                            }
                            assertEquals("test", itemName, "Incorrect configuration item");
                            return (T) configuration;
                        }
                    });

            // Obtain the momento
            TestConfiguration momento = endpoint.getRestMethods().get(0).getMomento(momentoKey);
            assertSame(configuration, momento, "Incorrect momento");

        }, this.validateAdditionalConfiguration());
    }

    @Test
    public void additionalMethodConfiguration() throws Exception {
        this.doTest((restArchitect, properties) -> {

            // Configure decorating
            Closure<TestConfiguration> configuration = new Closure<>();
            MomentoKey<TestConfiguration> momentoKey = restArchitect.addRestMethodDecorator((context) -> {
                configuration.value = context.getConfiguration("test", TestConfiguration.class);
                context.setMomento(configuration.value);
            });

            // Configure endpoint
            RestEndpoint endpoint = restArchitect.addRestService(false, HttpMethod.GET,
                    "/additionalConfiguration", "officefloor/rest/additionalConfiguration.GET.yaml",
                    properties, null);

            // Ensure correct method
            RestMethod method = endpoint.getRestMethods().get(0);
            assertEquals(HttpMethod.GET, method.getHttpMethod(), "Incorrect method");

            // Obtain the momento
            TestConfiguration momento = endpoint.getRestMethods().get(0).getMomento(momentoKey);
            assertSame(configuration.value, momento, "Should obtain momento");
            assertEquals("Daniel", momento.getName(), "Incorrect name");
            assertEquals(47, momento.getAge(), "Incorrect age");

        }, this.validateAdditionalConfiguration());
    }

    private Consumer<MockHttpServer> validateAdditionalConfiguration() {
        return (server) -> server.send(MockHttpServer.mockRequest("/additionalConfiguration")).assertJson(200, "configuration");
    }

    public static class AdditionalConfigurationProcedure {
        public void service(ObjectResponse<String> response) {
            response.send("configuration");
        }
    }

    @Test
    public void hierarchyOfConfiguration() throws Exception {
        this.doTest((restArchitect, properties) -> {

            // Configure decorating
            String momento = "TEST";
            MomentoKey<String> momentoKey = restArchitect.addRestMethodDecorator((context) -> {

                // Handle hierarchy endpoint
                if ("/root-segment/branch-segment/leaf-segment".equals(context.getPath().getPath())) {

                    // Ensure can get hierarchy of configuration
                    assertEquals("leaf-method", context.getConfiguration("level", String.class), "Configuration for REST method");
                    RestPathContext endpoint = context.getPath();
                    assertEquals("leaf-segment", endpoint.getConfiguration("level", String.class), "Configuration for REST endpoint");
                    RestPathContext branchSegment = endpoint.getParentPath();
                    assertEquals("branch-segment", branchSegment.getConfiguration("level", String.class), "Configuration for branch segment");
                    RestPathContext rootSegment = branchSegment.getParentPath();
                    assertEquals("root-segment", rootSegment.getConfiguration("level", String.class), "Configuration for root segment");
                    RestPathContext root = rootSegment.getParentPath();
                    assertEquals("root", root.getConfiguration("level", String.class), "Configuration for root");
                    assertNull(root.getParentPath(), "Should be root");

                    // Add the momento
                    context.setMomento(momento);
                }
            });

            // Configure endpoints
            Map<String, RestEndpoint> endpoints = restArchitect.addRestServices(false,"officefloor/rest", properties);

            // Ensure get momento (confirms hierarchy checked)
            RestEndpoint endpoint = endpoints.get("/root-segment/branch-segment/leaf-segment");
            RestMethod method = endpoint.getRestMethods().get(0);
            assertEquals(momento, method.getMomento(momentoKey), "Incorrect momento");

        }, this.validateHierarchyOfConfiguration());
    }

    private Consumer<MockHttpServer> validateHierarchyOfConfiguration() {
        return (server) -> server.send(MockHttpServer.mockRequest("/root-segment/branch-segment/leaf-segment")).assertJson(200, "configuration");
    }

    public static class HirarchyOfConfigurationProcedure {
        public void service(ObjectResponse<String> response) {
            response.send("configuration");
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TestConfiguration {
        private String name;
        private int age;
    }

    @Test
    public void loadAll() throws Exception {
        Consumer<MockHttpServer>[] executionValidations = new Consumer[] {
                this.validateRootGet(), this.validatePathGet(), this.validatePathParameterGet(),
                this.validateQueryParameterGet(), this.validateAdditionalConfiguration(), this.validateHierarchyOfConfiguration(),
                this.validateSecureGet()
        };
        this.doTest((restArchitect, properties) -> {

            // Add all REST endpoints
            Map<String, RestEndpoint> endpoints = restArchitect.addRestServices(false, "officefloor/rest", properties);

            // Ensure all end points registered
            assertEquals(executionValidations.length, endpoints.size(), "Incorrect number of endpoints");

        }, (server) -> {
            for (Consumer<MockHttpServer> validation : executionValidations) {
                validation.accept(server);
            }
        });
    }

    @Test
    public void overrideEndpointSecure() throws Exception {
        this.doTest(((restArchitect, properties) -> {

            // Configure decoration to secure end point
            restArchitect.addRestMethodDecorator((context) -> {
               context.setSecure(true);
            });

            // Add all services
            Map<String, RestEndpoint> endpoints = restArchitect.addRestServices(false, "officefloor/rest", properties);

            // Ensure all end points registered
            for (RestEndpoint endpoint : endpoints.values()) {
                for (RestMethod method : endpoint.getRestMethods()) {
                    assertTrue(method.isSecure(), "Should make method secure for " + method.getHttpMethod().getName() + " " + endpoint.getPath());
                }
            }

        }), (server) -> {
            server.send(MockHttpServer.mockRequest("/").secure(true)).assertJson(200, "GET");
        });
    }

    @Test
    public void directInvocation() throws Exception {

        // Compile capturing the external service inputs
        Map<String, ExternalServiceInput<ServerHttpConnection, ProcessAwareServerHttpConnectionManagedObject<ByteBuffer>>> externalServiceInputs = new HashMap<>();

        this.doTest(((restArchitect, properties) -> {

            // Load the rest end points
            Map<String, RestEndpoint> endpoints =  restArchitect.addRestServices(false, "officefloor/rest", properties);
            for (RestEndpoint endpoint : endpoints.values()) {
                for (RestMethod method : endpoint.getRestMethods()) {

                    // Register by qualifier
                    String qualifier = method.getHttpMethod().getName() + "_" + endpoint.getPath();
                    externalServiceInputs.put(qualifier, MockHttpServer.getExternalServiceInput(method.getHttpInput().getDirect()));
                }
            }


        }), (server) -> {
            this.assertDirectInvocation(HttpMethod.GET, "/", "/", "GET",  server, externalServiceInputs);
            this.assertDirectInvocation(HttpMethod.GET, "/path", "/path", "GET",  server, externalServiceInputs);
            this.assertDirectInvocation(HttpMethod.GET, "/{id}", "/1", "1",  server, externalServiceInputs);
            this.assertDirectInvocation(HttpMethod.GET, "/query", "/query?name=value", "value", server, externalServiceInputs);
            this.assertDirectInvocation(HttpMethod.GET, "/additionalConfiguration", "/additionalConfiguration", "configuration", server, externalServiceInputs);
        });
   }

    private void assertDirectInvocation(HttpMethod method, String restPath, String executePath, String expectedBody, MockHttpServer server, Map<String, ExternalServiceInput<ServerHttpConnection, ProcessAwareServerHttpConnectionManagedObject<ByteBuffer>>> externalServiceInputs) {

        // Obtain the direct invocation
        String qualifier = method.getName() + "_" + restPath;
        ExternalServiceInput<ServerHttpConnection, ProcessAwareServerHttpConnectionManagedObject<ByteBuffer>> externalServiceInput = externalServiceInputs.get(qualifier);
        assertNotNull(externalServiceInput, "External service input " + qualifier + " not found");

        // Undertake request
        MockHttpResponse response = server.direct(MockHttpServer.mockRequest(executePath).method(method), externalServiceInput);
        response.assertJson(200, expectedBody);
    }

    @Test
    public void httpInputInterceptor() throws Exception {
        this.doTest((restArchitect, properties) -> {

            // Add decorator for interceptor
            restArchitect.addRestMethodDecorator((context) -> {
                if (HttpMethod.GET.isEqual(context.getHttpMethod()) && (context.getPath().getParentPath() == null)) {
                    context.addHttpInputInterceptor(interceptContext -> {

                        // Create section to intercept
                        OfficeArchitect officeArchitect = interceptContext.getOfficeArchitect();
                        OfficeSection intercept = officeArchitect.addOfficeSection("INTERCEPT",
                                new ClassSectionSource(), InterceptProcedure.class.getName());

                        // Link section in for intercepting
                        interceptContext.link(intercept.getOfficeSectionInput("intercept"), intercept.getOfficeSectionOutput("proceed"));
                    });
                }
            });

            restArchitect.addRestServices(false, "officefloor/rest", properties);

        }, server -> {
            // Root GET is intercepted: header added and body still returned
            MockHttpResponse rootResponse = server.send(MockHttpServer.mockRequest("/"));
            rootResponse.assertJson(200, "GET");
            rootResponse.assertHeader("X-Intercepted", "true");

            // Path GET is not intercepted: no header
            MockHttpResponse pathResponse = server.send(MockHttpServer.mockRequest("/path"));
            pathResponse.assertJson(200, "GET");
            assertNull(pathResponse.getHeader("X-Intercepted"), "Path GET should not be intercepted");
        });
    }

    public static class InterceptProcedure {
        @Next("proceed")
        public void intercept(ServerHttpConnection connection) throws Exception {
            connection.getResponse().getHeaders().addHeader("X-Intercepted", "true");
        }
    }

    @Test
    public void restAvailable() throws Exception {
        Closure<Boolean> available = new Closure<>();
        this.doTest((restArchitect, properties) -> {
            available.value = restArchitect.isRestAvailable("officefloor/rest");
        }, server -> assertTrue(available.value, "Should be available when REST endpoint YAML files exist"));
    }

    @Test
    public void restAvailableWithNoDirectory() throws Exception {
        Closure<Boolean> available = new Closure<>();
        this.doTest((restArchitect, properties) -> {
            available.value = restArchitect.isRestAvailable("officefloor/nonexistent");
        }, server -> assertFalse(available.value, "Should not be available when directory does not exist"));
    }

    @Test
    public void restAvailableWithConfigurationOnly() throws Exception {
        Closure<Boolean> available = new Closure<>();
        this.doTest((restArchitect, properties) -> {
            available.value = restArchitect.isRestAvailable("officefloor/rest/config-only");
        }, server -> assertFalse(available.value, "Should not be available when only config YAML files exist (no HTTP method suffix)"));
    }

    public void doTest(HttpMethod method, String restPath, String composeLocation, Consumer<MockHttpServer> test) throws Exception {
        this.doTest((restArchitect, properties) -> {

            RestEndpoint endpoint = restArchitect.addRestService(false, method, restPath, composeLocation, properties, null);

            // Validate the end point
            assertEquals(restPath, endpoint.getPath(), "Incorrect path");

            // Ensure only the one method
            List<RestMethod> restMethods = endpoint.getRestMethods();
            assertEquals(1, restMethods.size(), "Should only be one method on end point");
            RestMethod restMethod = restMethods.get(0);

            assertEquals(method, restMethod.getHttpMethod(), "Incorrect HTTP method");
            assertNotNull(restMethod.getHttpInput(), "Must have HTTP Input");
            assertNotNull(restMethod.getServiceInput(), "Must have service input");
        }, test);
    }

    protected static interface Setup {
        void setup(RestArchitect architect, PropertyList properties) throws Exception;
    }

    protected void doTest(Setup setup, Consumer<MockHttpServer> test) throws Exception {
        WebCompileOfficeFloor compiler = new WebCompileOfficeFloor();
        compiler.web((context) -> {

            // Employ the architects
            OfficeArchitect officeArchitect = context.getOfficeArchitect();
            OfficeSourceContext officeSourceContext = context.getOfficeSourceContext();
            ComposeArchitect composeArchitect = ComposeEmployer.employComposeArchitect(officeArchitect, officeSourceContext);
            WebArchitect webArchitect = context.getWebArchitect();
            RestArchitect restArchitect = RestEmployer.employRestArchitect(officeArchitect, webArchitect, composeArchitect, officeSourceContext);

            // Configure object response
            webArchitect.addHttpObjectResponder(new JacksonHttpObjectResponderFactory(new ObjectMapper()));

            // Read the composition configuration of the tests (as configuration not read is an issue)
            restArchitect.addRestMethodDecorator((decoratorContext) -> {
                decoratorContext.getConfiguration("test", TestConfiguration.class);
                decoratorContext.getConfiguration("level", String.class);
            });

            // Add the rest servicing
            PropertyList properties = officeSourceContext.createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            setup.setup(restArchitect, properties);
        });
        Closure<MockHttpServer> server = new Closure<>();
        compiler.mockHttpServer((mockHttpServer) -> server.value = mockHttpServer);
        try (OfficeFloor officeFloor = compiler.compileAndOpenOfficeFloor()) {
            test.accept(server.value);
        }
    }

}
