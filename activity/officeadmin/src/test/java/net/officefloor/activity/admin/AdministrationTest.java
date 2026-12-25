/*-
 * #%L
 * Administration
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

package net.officefloor.activity.admin;

import net.officefloor.activity.admin.build.AdministrationArchitect;
import net.officefloor.activity.admin.build.AdministrationEmployer;
import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.administration.source.impl.AbstractAdministrationSource;
import net.officefloor.compile.spi.office.OfficeAdministration;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeGovernance;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.administration.Administration;
import net.officefloor.frame.api.administration.AdministrationContext;
import net.officefloor.frame.api.administration.AdministrationFactory;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.plugin.governance.clazz.ClassGovernanceSource;
import net.officefloor.plugin.governance.clazz.Enforce;
import net.officefloor.plugin.governance.clazz.Govern;
import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.plugin.clazz.Property;
import net.officefloor.frame.api.administration.GovernanceManager;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class AdministrationTest {

    private static final boolean isSupportFlows = true;

    private static final boolean isSupportGovernance = true;

    @Test
    public void simple() throws Throwable {
        MockSimple.managedObjects = null;
        this.doTest((admin, properties) ->
                Map.of("simple", admin.addAdministration("simple", "officefloor/admin/simple.yml", properties)));
        assertNotNull(MockSimple.managedObjects, "Should have administered managed objects");
    }

    /**
     * Properties configured for the class must be provided to it.
     */
    @Test
    public void classProperties() throws Throwable {
        MockProperty.value = null;
        this.doTest((admin, properties) ->
                Map.of("property", admin.addAdministration("property", "officefloor/properties/class-properties.yml", properties)));
        assertEquals("value", MockProperty.value, "Should provide properties to class");
    }

    public static class MockProperty {
        private static String value;
        public void admin(MockManagedObject[] managedObjects, @Property("configured") String value) {
            MockProperty.value = value;
        }
    }

    public static class MockSimple {
        private static MockManagedObject[] managedObjects;
        public void admin(MockManagedObject[] managedObjects) {
            MockSimple.managedObjects = managedObjects;
        }
    }

    /**
     * Administration with neither <code>class</code> nor <code>source</code> must be reported.
     */
    @Test
    public void noSource() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest((admin, properties) ->
                Map.of("simple", admin.addAdministration("simple", "officefloor/invalid/no-source.yml", properties))));
        assertTrue(failure.getMessage().contains("Must configure class or source for administration simple"), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Misspelt <code>administration</code> is read as a function, so must report the administration is missing.
     */
    @Test
    public void misspeltAdministration() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest((admin, properties) ->
                Map.of("simple", admin.addAdministration("simple", "officefloor/invalid/misspelt.yml", properties))));
        assertTrue(failure.getMessage().contains("Must configure administration for simple"), "Incorrect failure: " + failure.getMessage());
    }

    @Test
    public void complex() throws Throwable {
        ComplexAdministrationSource.exceptionToThrow = null;
        ComplexAdministrationSource.requiredProperty = null;
        ComplexAdministrationSource.managedObjects = null;
        HandleFlowService.parameter = null;
        MockGovernance.isEnforced = false;
        this.doTest((admin, properties) ->
                Map.of("complex", admin.addAdministration("complex", "officefloor/admin/complex.yml", properties)));
        assertEquals("configured", ComplexAdministrationSource.requiredProperty, "Can configure properties");
        assertNotNull(ComplexAdministrationSource.managedObjects, "Should have administered managed objects");
        if (isSupportFlows) {
            assertEquals("TEST", HandleFlowService.parameter, "Should handle flow");
        }
        if (isSupportGovernance) {
            assertTrue(MockGovernance.isEnforced, "Should enforce governance");
        }
    }

    @Test
    public void handleException() throws Throwable {
        ComplexAdministrationSource.exceptionToThrow = new IOException("TEST");
        HandleIOException.exception = null;
        this.doTest((admin, properties) ->
                Map.of("complex", admin.addAdministration("complex", "officefloor/admin/complex.yml", properties)));
        if (isSupportFlows) {
            assertSame(ComplexAdministrationSource.exceptionToThrow, HandleIOException.exception, "Should handle escalation");
        }
    }

    /**
     * Governance not known must be reported.
     */
    @Test
    public void unknownGovernance() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest((admin, properties) ->
                Map.of("complex", admin.addAdministration("complex", "officefloor/invalid/unknown-governance.yml", properties))));
        assertTrue(failure.getMessage().contains("Unknown governance missing"), "Incorrect failure: " + failure.getMessage());
    }

    public static enum FlowKeys {
        HANDLE_FLOW
    }

    public static enum GovernanceKeys {
        GOVERNANCE
    }

    public static class ComplexAdministrationSource extends AbstractAdministrationSource<MockManagedObject, FlowKeys, GovernanceKeys>
            implements AdministrationFactory<MockManagedObject, FlowKeys, GovernanceKeys>, Administration<MockManagedObject, FlowKeys, GovernanceKeys> {

        private static String requiredProperty;

        private static MockManagedObject[] managedObjects;

        private static IOException exceptionToThrow;

        @Override
        protected void loadSpecification(SpecificationContext context) {
            context.addProperty("required.property", "Required");
        }

        @Override
        protected void loadMetaData(MetaDataContext<MockManagedObject, FlowKeys, GovernanceKeys> context) throws Exception {
            requiredProperty = context.getAdministrationSourceContext().getProperty("required.property");
            context.setExtensionInterface(MockManagedObject.class);
            context.setAdministrationFactory(this);
            if (isSupportFlows) {
                context.addFlow(FlowKeys.HANDLE_FLOW, String.class);
                context.addEscalation(IOException.class);
            }
            if (isSupportGovernance) {
                context.addGovernance(GovernanceKeys.GOVERNANCE);
            }
        }

        @Override
        public Administration<MockManagedObject, FlowKeys, GovernanceKeys> createAdministration() throws Throwable {
            return this;
        }

        @Override
        public void administer(AdministrationContext<MockManagedObject, FlowKeys, GovernanceKeys> context) throws Throwable {
            managedObjects = context.getExtensions();
            if (isSupportFlows) {
                context.doFlow(FlowKeys.HANDLE_FLOW, "TEST", null);
            }
            if (isSupportGovernance) {
                GovernanceManager governance = context.getGovernance(GovernanceKeys.GOVERNANCE);
                governance.activateGovernance();
                governance.enforceGovernance();
            }
            if (isSupportFlows) {
                if (exceptionToThrow != null) {
                    throw exceptionToThrow;
                }
            }
        }
    }

    public static class HandleFlowService {
        private static String parameter;
        public void service(@Parameter String parameter) {
            HandleFlowService.parameter = parameter;
        }
    }

    public static class HandleIOException {
        private static IOException exception;
        public void service(@Parameter IOException exception) {
            HandleIOException.exception = exception;
        }
    }

    @Test
    public void directory() throws Throwable {
        MockSimple.managedObjects = null;
        ComplexAdministrationSource.requiredProperty = null;
        ComplexAdministrationSource.managedObjects = null;
        HandleFlowService.parameter = null;
        ComplexAdministrationSource.exceptionToThrow = null;
        this.doTest((admin, properties) ->
                admin.addAdministrations("officefloor/admin", properties));
        assertNotNull(MockSimple.managedObjects, "Should have administered managed objects");
        assertEquals("configured", ComplexAdministrationSource.requiredProperty, "Can configure properties");
        assertNotNull(ComplexAdministrationSource.managedObjects, "Should have administered managed objects");
        if (isSupportFlows) {
            assertEquals("TEST", HandleFlowService.parameter, "Should handle flow");
        }
    }

    @FunctionalInterface
    protected static interface SetupAdministration {
        Map<String, OfficeAdministration> setup(AdministrationArchitect adminArchitect,
                                                PropertyList properties) throws Exception;
    }

    private void doTest(SetupAdministration setup) throws Throwable {
        CompileOfficeFloor compile = new CompileOfficeFloor();
        compile.office((office) -> {

            // Employ architects
            OfficeArchitect officeArchitect = office.getOfficeArchitect();
            OfficeSourceContext sourceContext = office.getOfficeSourceContext();
            ComposeArchitect composeArchitect = ComposeEmployer.employComposeArchitect(officeArchitect, sourceContext);
            AdministrationArchitect adminArchitect = AdministrationEmployer.employAdministrationArchitect(officeArchitect, composeArchitect, sourceContext);

            // Add the governance for administration
            OfficeGovernance governance = officeArchitect.addOfficeGovernance("governance", ClassGovernanceSource.class.getName());
            governance.addProperty(ClassGovernanceSource.CLASS_NAME_PROPERTY_NAME, MockGovernance.class.getName());
            governance.enableAutoWireExtensions();
            adminArchitect.addGovernance("govern", governance);

            // Add servicing
            OfficeSection service = office.addSection("service", MockService.class);
            office.addManagedObject("mo", MockManagedObject.class, ManagedObjectScope.THREAD);

            // Add the managed object
            office.addManagedObject("MO", MockManagedObject.class, ManagedObjectScope.THREAD);

            // Setup the administration
            PropertyList properties = sourceContext.createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            Map<String, OfficeAdministration> adminMap = setup.setup(adminArchitect, properties);

            // Provide in alphabetical order
            List<OfficeAdministration> admins = adminMap.keySet().stream().sorted().map(adminMap::get).toList();

            // Configure pre-administration
            office.getOfficeArchitect().addManagedFunctionAugmentor((augmentContext) -> {
                // Only administer the service (not the handlers of the administration)
                if (!"service.service".equals(augmentContext.getManagedFunctionName())) {
                    return;
                }
                for (OfficeAdministration admin : admins) {
                    augmentContext.addPreAdministration(admin);
                }
            });
        });
        try (OfficeFloor officeFloor = compile.compileAndOpenOfficeFloor()) {
            CompileOfficeFloor.invokeProcess(officeFloor, "service.service", null);
        }
    }

    public static class MockService {
        public void service() {
        }
    }

    public static class MockManagedObject {
    }

    public static class MockGovernance {

        private static boolean isEnforced = false;

        @Govern
        public void govern(MockManagedObject managedObject) {
        }

        @Enforce
        public void enforce() {
            isEnforced = true;
        }
    }

}
