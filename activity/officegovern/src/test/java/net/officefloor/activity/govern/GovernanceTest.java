/*-
 * #%L
 * Governance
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

package net.officefloor.activity.govern;

import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.activity.govern.build.GovernanceArchitect;
import net.officefloor.activity.govern.build.GovernanceEmployer;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.governance.source.impl.AbstractGovernanceSource;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeGovernance;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.governance.GovernanceContext;
import net.officefloor.frame.api.governance.GovernanceFactory;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.source.TestSource;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.plugin.governance.clazz.Enforce;
import net.officefloor.plugin.governance.clazz.Govern;
import net.officefloor.plugin.section.clazz.Parameter;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.sql.SQLException;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GovernanceTest {

    @Test
    public void simple() throws Throwable {
        this.doTest(((governArchitect, properties, service) -> {
            OfficeGovernance governance = governArchitect.addGovernance("simple", "officefloor/govern/simple.yml", properties);
            service.addGovernance(governance);
        }), SimpleGovernance.class);
    }

    public static class SimpleGovernance {

        @Govern
        public void govern(MockManagedObject managedObject) {
            managedObject.governances.add(this);
        }

        @Enforce
        public void enforce() {
        }
    }

    /**
     * Governance with neither <code>class</code> nor <code>source</code> must be reported.
     */
    @Test
    public void noSource() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(((governArchitect, properties, service) -> {
            governArchitect.addGovernance("simple", "officefloor/invalid/no-source.yml", properties);
        })));
        assertTrue(failure.getMessage().contains("Must configure class or source for governance simple"), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Misspelt <code>governance</code> is read as a function, so must report the governance is missing.
     */
    @Test
    public void misspeltGovernance() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(((governArchitect, properties, service) -> {
            governArchitect.addGovernance("simple", "officefloor/invalid/misspelt.yml", properties);
        })));
        assertTrue(failure.getMessage().contains("Must configure governance for simple"), "Incorrect failure: " + failure.getMessage());
    }

    @Test
    public void complete() throws Throwable {
        CompleteGovernance.failure = null;
        LogicService.isRun = false;
        this.doTest(((governArchitect, properties, service) -> {
            OfficeGovernance governance = governArchitect.addGovernance("complete", "officefloor/govern/complete.yml", properties);
            service.addGovernance(governance);
        }), CompleteGovernance.class);
        assertTrue(LogicService.isRun, "Should run handler of the flow");
    }

    /**
     * Handler configured for the escalation of the governance must be run.
     */
    @Test
    public void escalation() throws Throwable {
        CompleteGovernance.failure = new IOException("TEST");
        IoHandlerService.exception = null;
        try {
            this.doTest(((governArchitect, properties, service) -> {
                OfficeGovernance governance = governArchitect.addGovernance("complete", "officefloor/govern/complete.yml", properties);
                service.addGovernance(governance);
            }), CompleteGovernance.class);
            assertSame(CompleteGovernance.failure, IoHandlerService.exception, "Should handle escalation");
        } finally {
            CompleteGovernance.failure = null;
        }
    }

    @TestSource
    public static class CompleteGovernance extends AbstractGovernanceSource<MockManagedObject, CompleteGovernance.FlowKeys>
            implements GovernanceFactory<MockManagedObject, CompleteGovernance.FlowKeys>, Governance<MockManagedObject, CompleteGovernance.FlowKeys> {

        public static enum FlowKeys {
            FLOW
        }

        private static IOException failure = null;

        @Override
        protected void loadSpecification(SpecificationContext context) {
            context.addProperty("property");
        }

        @Override
        protected void loadMetaData(MetaDataContext<MockManagedObject, FlowKeys> context) throws Exception {

            // Ensure provide configuration
            assertEquals("available", context.getGovernanceSourceContext().getProperty("property"), "Should configure property");

            // Configure meta-data
            context.setExtensionInterface(MockManagedObject.class);
            context.setGovernanceFactory(this);
            context.addFlow(FlowKeys.FLOW, null);
            context.addEscalation(IOException.class);
            context.addEscalation(SQLException.class);
        }

        @Override
        public Governance<MockManagedObject, FlowKeys> createGovernance() throws Throwable {
            return this;
        }

        @Override
        public void governManagedObject(MockManagedObject managedObjectExtension, GovernanceContext<FlowKeys> context) throws Throwable {
            managedObjectExtension.governances.add(this);
            context.doFlow(FlowKeys.FLOW, null, null);
            if (failure != null) {
                throw failure;
            }
        }

        @Override
        public void enforceGovernance(GovernanceContext<FlowKeys> context) throws Throwable {
            // Only testing setup
        }

        @Override
        public void disregardGovernance(GovernanceContext<FlowKeys> context) throws Throwable {
            // Only testing setup
        }
    }

    public static class LogicService {
        private static boolean isRun = false;
        public void service() {
            isRun = true;
        }
    }

    public static class IoHandlerService {
        private static IOException exception = null;
        public void handle(@Parameter IOException ex) {
            exception = ex;
        }
    }

    public static class SqlHandlerService {
        public void handle(@Parameter SQLException ex) {
        }
    }

    @Test
    public void directory() throws Throwable {
        this.doTest(((governArchitect, properties, service) -> {
            Map<String, OfficeGovernance> governances = governArchitect.addGovernances("officefloor/govern", properties);
            OfficeGovernance simple = governances.get("simple");
            assertNotNull(simple, "Should have simple governance");
            OfficeGovernance complete = governances.get("complete");
            assertNotNull(complete, "Should have complete governance");
            service.addGovernance(simple);
            service.addGovernance(complete);
        }), CompleteGovernance.class, SimpleGovernance.class);

    }

    @FunctionalInterface
    protected static interface SetupGovernance {
        void setup(GovernanceArchitect governArchitect,
                                PropertyList properties, OfficeSection service) throws Exception;
    }

    private void doTest(SetupGovernance setup, Class<?>... expectedGoverance) throws Throwable {
        CompileOfficeFloor compile = new CompileOfficeFloor();
        compile.office((office) -> {

            // Employ architects
            OfficeArchitect officeArchitect = office.getOfficeArchitect();
            OfficeSourceContext sourceContext = office.getOfficeSourceContext();
            ComposeArchitect composeArchitect = ComposeEmployer.employComposeArchitect(officeArchitect, sourceContext);
            GovernanceArchitect governArchitect = GovernanceEmployer.employGovernanceArchitect(officeArchitect, composeArchitect, sourceContext);

            // Add servicing
            OfficeSection service = office.addSection("service", MockService.class);
            office.addManagedObject("mo", MockManagedObject.class, ManagedObjectScope.THREAD);

            // Setup the governance
            PropertyList properties = sourceContext.createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            setup.setup(governArchitect, properties, service);
        });
        try (OfficeFloor officeFloor = compile.compileAndOpenOfficeFloor()) {
            MockService.governances = null;
            CompileOfficeFloor.invokeProcess(officeFloor, "service.service", null);
            assertEquals(expectedGoverance.length, MockService.governances.size(), "Incorrect number of governances");
            for (int i = 0; i < expectedGoverance.length; i++) {
                assertEquals(expectedGoverance[i], MockService.governances.get(i).getClass(), "Incorrect governance " + i);
            }
        }
    }

    public static class MockService {
        public static List<Object> governances = null;
        public void service(MockManagedObject mo) {
            governances = mo.governances;
        }
    }

    public static class MockManagedObject {
        public List<Object> governances = new LinkedList<>();
    }

}
