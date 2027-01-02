/*-
 * #%L
 * Managed Object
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

package net.officefloor.activity.managedobject;

import net.officefloor.compile.impl.issues.AbstractCompilerIssues;
import net.officefloor.compile.impl.issues.DefaultCompilerIssue;
import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.managedobject.source.ManagedObjectFunctionBuilder;
import net.officefloor.frame.api.managedobject.source.ManagedObjectSourceContext;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.List;

import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.activity.managedobject.build.ManagedObjectArchitect;
import net.officefloor.activity.managedobject.build.ManagedObjectEmployer;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.managedobject.CoordinatingManagedObject;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.ObjectRegistry;
import net.officefloor.frame.api.managedobject.source.ManagedObjectExecuteContext;
import net.officefloor.frame.api.managedobject.source.impl.AbstractManagedObjectSource;
import net.officefloor.frame.api.source.TestSource;
import net.officefloor.plugin.clazz.Dependency;
import net.officefloor.plugin.clazz.Qualified;
import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.plugin.clazz.Property;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ManagedObjectTest {

    @Test
    public void simple() throws Throwable {
        SimpleService.managedObject = null;
        this.doTest(SimpleService.class, (moArchitect, properties) ->
                moArchitect.addManagedObject("MO", "officefloor/managedobjects/simple.yml", properties));
        assertNotNull(SimpleService.managedObject, "Should have injected managed object");
    }

    /**
     * Misspelt key of the managed object (<code>scop</code>) must not be dropped.
     */
    @Test
    public void unknownKey() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleService.class, (moArchitect, properties) ->
                moArchitect.addManagedObject("MO", "officefloor/invalid/unknown-key.yml", properties)));
        assertTrue(failure.getMessage().contains("\"scop\""), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Managed object with neither <code>class</code> nor <code>source</code> must be reported.
     */
    @Test
    public void noSource() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleService.class, (moArchitect, properties) ->
                moArchitect.addManagedObject("MO", "officefloor/invalid/no-source.yml", properties)));
        assertTrue(failure.getMessage().contains("Must configure class or source for managed-object MO"), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Misspelt <code>managed-object</code> is read as a function, so must report the managed object is missing.
     */
    @Test
    public void misspeltManagedObject() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleService.class, (moArchitect, properties) ->
                moArchitect.addManagedObject("MO", "officefloor/invalid/misspelt.yml", properties)));
        assertTrue(failure.getMessage().contains("Must configure managed-object for MO"), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Properties configured for the class must be provided to it.
     */
    @Test
    public void classProperties() throws Throwable {
        PropertyService.managedObject = null;
        this.doTest(PropertyService.class, (moArchitect, properties) ->
                moArchitect.addManagedObject("MO", "officefloor/properties/class-properties.yml", properties));
        assertNotNull(PropertyService.managedObject, "Should have injected managed object");
        assertEquals("value", PropertyService.managedObject.value, "Should provide properties to class");
    }

    public static class MockProperty {
        private final String value;
        public MockProperty(@Property("configured") String value) {
            this.value = value;
        }
    }

    public static class PropertyService {
        private static MockProperty managedObject;
        public void service(MockProperty managedObject) {
            PropertyService.managedObject = managedObject;
        }
    }

    public static class SimpleService {
        private static MockSimple managedObject;
        public void service(MockSimple managedObject) {
            SimpleService.managedObject = managedObject;
        }
    }

    public static class MockSimple {
    }

    @Test
    public void dependency() throws Throwable {
        DependencyService.managedObject = null;
        this.doTest(DependencyService.class, ((moArchitect, properties) -> {
            moArchitect.addManagedObject("simple", "officefloor/managedobjects/simple.yml", properties);
            moArchitect.addManagedObject("dependency", "officefloor/managedobjects/dependency.yml", properties);
        }));
        assertNotNull(DependencyService.managedObject, "Should have injected managed object");
        assertNotNull(DependencyService.managedObject.simple, "Should have dependency injected");
    }

    public static class DependencyService {
        private static MockDependency managedObject;
        public void service(MockDependency managedObject) {
            DependencyService.managedObject = managedObject;
        }
    }

    public static class MockDependency {
        private @Dependency MockSimple simple;
    }

    @Test
    public void qualifiedManagedObject() throws Throwable {
        QualifiedManagedObjectService.managedObject = null;
        this.doTest(QualifiedManagedObjectService.class, ((moArchitect, properties) -> {
            moArchitect.addManagedObject("qualified-one", "officefloor/managedobjects/qualified-one.yml", properties);
            moArchitect.addManagedObject("qualified-two", "officefloor/managedobjects/qualified-two.yml", properties);
        }));
        assertInstanceOf(MockQualifiedManagedObjectOne.class, QualifiedManagedObjectService.managedObject, "Should inject qualified managed object");
    }

    public static class QualifiedManagedObjectService {
        private static MockQualifiedManagedObject managedObject;
        public void service(@Qualified("qualified-one") MockQualifiedManagedObject managedObject) {
            QualifiedManagedObjectService.managedObject = managedObject;
        }
    }

    public static interface MockQualifiedManagedObject {
    }

    public static class MockQualifiedManagedObjectOne implements MockQualifiedManagedObject {
    }

    public static class MockQualifiedManagedObjectTwo implements MockQualifiedManagedObject {
    }

    @Test
    public void qualifiedDependency() throws Throwable {
        QualifiedDependencyService.managedObject = null;
        this.doTest(QualifiedDependencyService.class, ((moArchitect, properties) -> {
            moArchitect.addManagedObject("qualified-one", "officefloor/managedobjects/qualified-one.yml", properties);
            moArchitect.addManagedObject("qualified-two", "officefloor/managedobjects/qualified-two.yml", properties);
            moArchitect.addManagedObject("qualified-dependency", "officefloor/managedobjects/qualified-dependency.yml", properties);
        }));
        assertNotNull(QualifiedDependencyService.managedObject, "Should inject managed object");
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, QualifiedDependencyService.managedObject.dependency, "Should inject qualified managed object");
    }

    public static class QualifiedDependencyService {
        public static MockQualifiedDependency managedObject;
        public void service(MockQualifiedDependency managedObject) {
            QualifiedDependencyService.managedObject = managedObject;
        }
    }

    public static class MockQualifiedDependency {
        private @Qualified("qualified-two") @Dependency MockQualifiedManagedObject dependency;
    }

    @Test
    public void configuredQualifiedDependency() throws Throwable {
        UnqualifiedDependencyService.managedObject = null;
        this.doTest(UnqualifiedDependencyService.class, ((moArchitect, properties) -> {
            this.addQualified(moArchitect, properties);
            moArchitect.addManagedObject("configured", "officefloor/dependencies/configured.yml", properties);
        }));
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, UnqualifiedDependencyService.managedObject.dependency, "Should inject by configured qualifier");
    }

    public static class UnqualifiedDependencyService {
        public static MockUnqualifiedDependency managedObject;
        public void service(MockUnqualifiedDependency managedObject) {
            UnqualifiedDependencyService.managedObject = managedObject;
        }
    }

    public static class MockUnqualifiedDependency {
        private @Dependency MockQualifiedManagedObject dependency;
    }

    /**
     * Ensure qualifies all uses of the dependency: by the object, by the object input with a flow and by a start up function.
     */
    @Test
    public void configuredQualifiedDependencyOfSource() throws Throwable {
        MockDependenciesManagedObjectSource.startupDependency = null;
        DependenciesService.dependency = null;
        DependenciesFlowService.dependency = null;
        this.doTest(DependenciesService.class, ((moArchitect, properties) -> {
            // Dependencies of input must be process scoped
            moArchitect.addManagedObject("qualified-one", "officefloor/dependencies/process-one.yml", properties);
            moArchitect.addManagedObject("qualified-two", "officefloor/dependencies/process-two.yml", properties);
            moArchitect.addManagedObject("source", "officefloor/dependencies/source.yml", properties);
        }));
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, DependenciesService.dependency, "Incorrect dependency of object");
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, DependenciesFlowService.dependency, "Incorrect dependency of input");
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, MockDependenciesManagedObjectSource.startupDependency, "Incorrect dependency of start up function");
    }

    public static class DependenciesService {
        private static MockQualifiedManagedObject dependency;
        public void service(MockDependenciesManagedObjectSource managedObject) {
            dependency = managedObject.dependency;
        }
    }

    public static class DependenciesFlowService {
        private static MockQualifiedManagedObject dependency;
        public void service(MockDependenciesManagedObjectSource managedObject) {
            dependency = managedObject.dependency;
        }
    }

    public static enum QualifiedKeys {
        DEPENDENCY
    }

    @TestSource
    public static class MockDependenciesManagedObjectSource extends AbstractManagedObjectSource<QualifiedKeys, FlowKeys>
            implements CoordinatingManagedObject<QualifiedKeys> {

        private static MockQualifiedManagedObject startupDependency;

        private MockQualifiedManagedObject dependency;

        @Override
        protected void loadSpecification(SpecificationContext context) {
            // No specification
        }

        @Override
        protected void loadMetaData(MetaDataContext<QualifiedKeys, FlowKeys> context) throws Exception {
            context.setObjectClass(this.getClass());
            context.setManagedObjectClass(this.getClass());
            context.addDependency(QualifiedKeys.DEPENDENCY, MockQualifiedManagedObject.class);
            context.addFlow(FlowKeys.HANDLE_FLOW, null);

            // Provide start up function with dependency
            ManagedObjectSourceContext<FlowKeys> mosContext = context.getManagedObjectSourceContext();
            ManagedObjectFunctionBuilder<Indexed, None> startup = mosContext.addManagedFunction("STARTUP",
                    () -> (functionContext) -> startupDependency = (MockQualifiedManagedObject) functionContext.getObject(0));
            startup.linkObject(0, mosContext.addFunctionDependency("FUNCTION_DEPENDENCY", MockQualifiedManagedObject.class));
            mosContext.addStartupFunction("STARTUP", null);
        }

        @Override
        public void start(ManagedObjectExecuteContext<FlowKeys> context) throws Exception {
            context.invokeStartupProcess(FlowKeys.HANDLE_FLOW, null, new MockDependenciesManagedObjectSource(), null);
        }

        @Override
        protected ManagedObject getManagedObject() throws Throwable {
            return new MockDependenciesManagedObjectSource();
        }

        @Override
        public void loadObjects(ObjectRegistry<QualifiedKeys> registry) throws Throwable {
            this.dependency = (MockQualifiedManagedObject) registry.getObject(QualifiedKeys.DEPENDENCY);
        }

        @Override
        public Object getObject() throws Throwable {
            return this;
        }
    }

    @Test
    public void unknownDependency() throws Throwable {
        this.doIssueTest("unknown", "No dependency of type java.sql.Connection for managed-object unknown (has "
                + MockQualifiedManagedObject.class.getName() + ")");
    }

    @Test
    public void dependencyWithoutQualifier() throws Throwable {
        this.doIssueTest("blank", "Must configure qualifier for dependency " + MockQualifiedManagedObject.class.getName()
                + " of managed-object blank");
    }

    private void addQualified(ManagedObjectArchitect moArchitect, PropertyList properties) throws Exception {
        moArchitect.addManagedObject("qualified-one", "officefloor/managedobjects/qualified-one.yml", properties);
        moArchitect.addManagedObject("qualified-two", "officefloor/managedobjects/qualified-two.yml", properties);
    }

    private void doIssueTest(String name, String expectedIssue) throws Throwable {
        List<String> issues = new ArrayList<>();
        CompileOfficeFloor compile = new CompileOfficeFloor();
        compile.getOfficeFloorCompiler().setCompilerIssues(new AbstractCompilerIssues() {
            @Override
            protected void handleDefaultIssue(DefaultCompilerIssue issue) {
                issues.add(issue.getIssueDescription());
            }
        });
        this.doTest(compile, UnqualifiedDependencyService.class, (moArchitect, properties) -> {
            moArchitect.addManagedObject("qualified-two", "officefloor/managedobjects/qualified-two.yml", properties);
            moArchitect.addManagedObject(name, "officefloor/dependencies/" + name + ".yml", properties);
        }, () -> compile.compileOfficeFloor());
        assertTrue(issues.contains(expectedIssue), "Should have issue: " + expectedIssue + " but was " + issues);
    }

    @Test
    public void input() throws Throwable {
        MockInputManagedObjectSource.requiredProperty = null;
        FlowService.parameter = null;
        InputService.managedObject = null;
        this.doTest(InputService.class, ((moArchitect, properties) -> {
                moArchitect.addManagedObject("input", "officefloor/managedobjects/input.yml", properties);
                moArchitect.addManagedObject("input-dependency", "officefloor/managedobjects/input-dependency.yml", properties);
            }));
        assertEquals("configured", MockInputManagedObjectSource.requiredProperty, "Should provide property");
        assertNotNull(InputService.managedObject, "Should have injected managed object");
        assertNotNull(InputService.managedObject.dependency, "Should inject input managed object dependency");
        assertEquals("TEST", FlowService.parameter, "Should invoke flow");
        assertNotNull(FlowService.managedObject, "Should provide input managed object");
        assertNotNull(FlowService.managedObject.dependency, "Should inject flow invoked managed object dependency");
    }

    public static class InputService {
        private static MockInputManagedObjectSource managedObject;
        public void service(MockInputManagedObjectSource managedObject) {
            InputService.managedObject = managedObject;
        }
    }

    public static class FlowService {
        private static String parameter;
        private static MockInputManagedObjectSource managedObject;
        public void service(@Parameter String parameter, MockInputManagedObjectSource managedObject) {
            FlowService.parameter = parameter;
            FlowService.managedObject = managedObject;
        }
    }

    public static class MockInputDependency {
    }

    public static enum DependencyKeys {
        MOCK_INPUT_DEPENDENCY
    }

    public static enum FlowKeys {
        HANDLE_FLOW
    }

    @TestSource
    public static class MockInputManagedObjectSource extends AbstractManagedObjectSource<DependencyKeys, FlowKeys>
            implements CoordinatingManagedObject<DependencyKeys> {

        private static String requiredProperty = null;

        private MockInputDependency dependency = null;

        @Override
        protected void loadSpecification(SpecificationContext context) {
            context.addProperty("required.property", "Required");
        }

        @Override
        protected void loadMetaData(MetaDataContext<DependencyKeys, FlowKeys> context) throws Exception {
            requiredProperty = context.getManagedObjectSourceContext().getProperty("required.property");
            context.setObjectClass(this.getClass());
            context.setManagedObjectClass(this.getClass());
            context.addDependency(DependencyKeys.MOCK_INPUT_DEPENDENCY, MockInputDependency.class);
            context.addFlow(FlowKeys.HANDLE_FLOW, String.class);
        }

        @Override
        public void start(ManagedObjectExecuteContext<FlowKeys> context) throws Exception {
            context.invokeStartupProcess(FlowKeys.HANDLE_FLOW, "TEST", this, null);
        }

        @Override
        protected ManagedObject getManagedObject() throws Throwable {
            return this;
        }

        @Override
        public void loadObjects(ObjectRegistry<DependencyKeys> registry) throws Throwable {
            this.dependency = (MockInputDependency) registry.getObject(DependencyKeys.MOCK_INPUT_DEPENDENCY);
        }

        @Override
        public Object getObject() throws Throwable {
            return this;
        }
    }

    @Test
    public void directory() throws Throwable {
        DirectoryService.simple = null;
        DirectoryService.dependency = null;
        DirectoryService.qualifiedManagedObject = null;
        DirectoryService.qualifiedDependency = null;
        DirectoryService.input = null;
        this.doTest(DirectoryService.class, ((moArchitect, properties) ->
                moArchitect.addManagedObjects("officefloor/managedobjects", properties)));
        assertNotNull(DirectoryService.simple, "Simple should be injected");
        assertNotNull(DirectoryService.dependency, "Dependency should be injected");
        assertSame(DirectoryService.simple, DirectoryService.dependency.simple, "Should be same object injected");
        assertInstanceOf(MockQualifiedManagedObjectOne.class, DirectoryService.qualifiedManagedObject, "Should inject correct qualified managed object");
        assertNotNull(DirectoryService.qualifiedDependency, "Should inject managed object with qualified dependency");
        assertInstanceOf(MockQualifiedManagedObjectTwo.class, DirectoryService.qualifiedDependency.dependency, "Should inject appropriate qualified managed object dependency");
        assertNotNull(DirectoryService.input, "Input should be injected");
        assertNotNull(DirectoryService.input.dependency, "Should inject input dependency");
    }

    public static class DirectoryService {
        private static MockSimple simple;
        private static MockDependency dependency;
        private static MockQualifiedManagedObject qualifiedManagedObject;
        private static MockQualifiedDependency qualifiedDependency;
        private static MockInputManagedObjectSource input;
        public void service(MockSimple simple, MockDependency dependency,
                            @Qualified("qualified-one") MockQualifiedManagedObject qualifiedManagedObject,
                            MockQualifiedDependency qualifiedDependency,
                            MockInputManagedObjectSource input) {
            DirectoryService.simple = simple;
            DirectoryService.dependency = dependency;
            DirectoryService.qualifiedManagedObject = qualifiedManagedObject;
            DirectoryService.qualifiedDependency = qualifiedDependency;
            DirectoryService.input = input;
        }
    }

    @FunctionalInterface
    protected static interface SetupManagedObjects {
        void setup(ManagedObjectArchitect moArchitect, PropertyList propertyList) throws Exception;
    }

    private void doTest(Class<?> sectionClass, SetupManagedObjects setup) throws Throwable {
        CompileOfficeFloor compile = new CompileOfficeFloor();
        this.doTest(compile, sectionClass, setup, () -> {
            try (OfficeFloor officeFloor = compile.compileAndOpenOfficeFloor()) {
                CompileOfficeFloor.invokeProcess(officeFloor, "SECTION.service", null);
            }
        });
    }

    private void doTest(CompileOfficeFloor compile, Class<?> sectionClass, SetupManagedObjects setup, Executable run) throws Throwable {
        compile.office((context) -> {

            // Load the architects
            OfficeArchitect officeArchitect = context.getOfficeArchitect();
            OfficeSourceContext sourceContext = context.getOfficeSourceContext();
            ComposeArchitect composeArchitect = ComposeEmployer.employComposeArchitect(officeArchitect, sourceContext);
            ManagedObjectArchitect moArchitect = ManagedObjectEmployer.employManagedObjectArchitect(officeArchitect, composeArchitect, sourceContext);

            // Add the managed object
            PropertyList properties = sourceContext.createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            setup.setup(moArchitect, properties);

            // Include function to use managed object
            context.addSection("SECTION", sectionClass);
        });
        run.execute();
    }

}
