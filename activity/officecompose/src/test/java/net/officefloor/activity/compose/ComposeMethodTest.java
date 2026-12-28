/*-
 * #%L
 * Composition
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

package net.officefloor.activity.compose;

import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.compile.impl.issues.AbstractCompilerIssues;
import net.officefloor.compile.impl.issues.DefaultCompilerIssue;
import net.officefloor.compile.issues.CompilerIssue;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.compile.spi.office.OfficeSectionInput;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.plugin.section.clazz.Next;
import net.officefloor.plugin.section.clazz.Parameter;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensure the configuration selecting what a function runs is not ignored.
 */
public class ComposeMethodTest {

    /**
     * Method configured for class with the one method is used.
     */
    @Test
    public void matchingMethod() throws Throwable {
        assertEquals(List.of(), this.compile("matchingMethod.yml"), "Should be no issue");
        assertEquals(List.of("service"), invoked, "Should run the method");
    }

    /**
     * Method configured that is not on the class (having the one method) is reported.
     */
    @Test
    public void unknownMethod() throws Throwable {
        assertIssue(this.compile("unknownMethod.yml"), "Method other not found");
    }

    /**
     * Bridge method (of the compiler) is not another method.
     */
    @Test
    public void bridgeMethod() throws Throwable {
        assertEquals(List.of(), this.compile("bridgeMethod.yml"), "Should be no issue");
        assertEquals(List.of("accept"), invoked, "Should run the method");
    }

    /**
     * Method configured with more than one method of that name is reported.
     */
    @Test
    public void overloaded() throws Throwable {
        assertIssue(this.compile("overloaded.yml"), "run is overloaded");
    }

    /**
     * Class with only methods of the one name is reported as overloaded.
     */
    @Test
    public void overloadedNoMethod() throws Throwable {
        assertIssue(this.compile("overloadedNoMethod.yml"), "run is overloaded");
    }

    /**
     * Function may not be both a class and a custom procedure.
     */
    @Test
    public void classAndProcedure() throws Throwable {
        assertIssue(this.compile("classAndProcedure.yml"), "procedure");
    }

    /**
     * Function may not be both a class and a section.
     */
    @Test
    public void classAndSource() throws Throwable {
        assertIssue(this.compile("classAndSource.yml"), "source");
    }

    /**
     * Input may not be configured for a class.
     */
    @Test
    public void classAndInput() throws Throwable {
        assertIssue(this.compile("classAndInput.yml"), "input");
    }

    /**
     * Function may not be both a custom procedure and a section.
     */
    @Test
    public void procedureAndSource() throws Throwable {
        assertIssue(this.compile("procedureAndSource.yml"), "source");
    }

    /**
     * Method may not be configured for a section.
     */
    @Test
    public void sourceAndMethod() throws Throwable {
        assertIssue(this.compile("sourceAndMethod.yml"), "method");
    }

    /**
     * Input configured for section with the one input is used.
     */
    @Test
    public void matchingInput() throws Throwable {
        MockSectionSource.clear();
        assertEquals(List.of(), this.compile("matchingInput.yml"), "Should be no issue");
        assertTrue(MockSectionSource.isInvoked("function"), "Should run the input");
    }

    /**
     * Input configured that is not on the section (having the one input) is reported.
     */
    @Test
    public void unknownInput() throws Throwable {
        assertIssue(this.compile("unknownInput.yml"), "input 'other' not found");
    }

    private static final List<String> invoked = new ArrayList<>();

    public static class Single {
        public void service() {
            invoked.add("service");
        }
    }

    public static class Bridged implements Consumer<String> {
        @Override
        public void accept(@Parameter String value) {
            invoked.add("accept");
        }
    }

    public static class Overloaded {
        public void run() {
            invoked.add("run()");
        }

        public void run(@Parameter String value) {
            invoked.add("run(String)");
        }
    }

    public static class Trigger {
        @Next("handle")
        public void trigger() {
        }
    }

    private static void describe(DefaultCompilerIssue issue, StringBuilder description) {
        description.append(issue.getIssueDescription());
        for (Throwable cause = issue.getCause(); cause != null; cause = cause.getCause()) {
            description.append(" / ").append(cause.getMessage());
        }
        for (CompilerIssue cause : issue.getCauses()) {
            if (cause instanceof DefaultCompilerIssue) {
                description.append(" / ");
                describe((DefaultCompilerIssue) cause, description);
            }
        }
    }

    private static void assertIssue(List<String> issues, String message) {
        assertEquals(1, issues.size(), "Incorrect number of issues: " + issues);
        assertTrue(issues.get(0).contains(message), "Incorrect issue (expecting: " + message + "): " + issues);
        assertEquals(List.of(), invoked, "Should not run");
    }

    /**
     * Compiles the composition and, if no issues, runs it.
     *
     * @param resourceName Name of the resource.
     * @return Descriptions of the issues.
     */
    private List<String> compile(String resourceName) throws Throwable {

        // Reset
        invoked.clear();

        // Capture the issues
        List<String> issues = new ArrayList<>();
        CompileOfficeFloor compiler = new CompileOfficeFloor();
        compiler.getOfficeFloorCompiler().setCompilerIssues(new AbstractCompilerIssues() {
            @Override
            protected void handleDefaultIssue(DefaultCompilerIssue issue) {
                StringBuilder description = new StringBuilder();
                describe(issue, description);
                issues.add(description.toString());
            }
        });

        // Compile
        compiler.office((office) -> {
            ComposeArchitect architect = ComposeEmployer.employComposeArchitect(office.getOfficeArchitect(), office.getOfficeSourceContext());
            PropertyList properties = office.getOfficeSourceContext().createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            OfficeSectionInput input = architect.addComposition("compose", (composeContext) -> composeContext.getStartFunction(),
                    "method/" + resourceName, properties, ComposeConfiguration.class);
            OfficeSection trigger = office.addSection("trigger", Trigger.class);
            office.getOfficeArchitect().link(trigger.getOfficeSectionOutput("handle"), input);
        });
        try (OfficeFloor officeFloor = compiler.compileOfficeFloor()) {
            if (issues.isEmpty()) {
                assertNotNull(officeFloor, "Should compile");
                officeFloor.openOfficeFloor();
                CompileOfficeFloor.invokeProcess(officeFloor, "trigger.trigger", null);
            }
        }
        return issues;
    }

}
