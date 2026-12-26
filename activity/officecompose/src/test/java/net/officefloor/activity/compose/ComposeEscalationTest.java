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
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.compile.spi.office.OfficeSectionInput;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.plugin.section.clazz.Next;
import net.officefloor.plugin.section.clazz.Parameter;
import org.junit.jupiter.api.Test;

import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures the escalations of a composition are handled as configured.
 */
public class ComposeEscalationTest {

    /**
     * Escalation configured on the composition handles its sub types.
     */
    @Test
    public void compositionSuperType() throws Throwable {
        assertEquals(List.of(), this.compile("compositionSuperType.yml"), "Should be no issue");
        assertSame(Thrower.FAILURE, GenericHandler.exception, "Should be handled");
    }

    /**
     * Escalation configured on the function handles its sub types.
     */
    @Test
    public void functionSuperType() throws Throwable {
        assertEquals(List.of(), this.compile("functionSuperType.yml"), "Should be no issue");
        assertSame(Thrower.FAILURE, GenericHandler.exception, "Should be handled");
    }

    /**
     * Most specific escalation configured handles the escalation.
     */
    @Test
    public void mostSpecific() throws Throwable {
        assertEquals(List.of(), this.compile("mostSpecific.yml"), "Should be no issue");
        assertSame(Thrower.FAILURE, SpecificHandler.exception, "Should be handled by most specific");
        assertNull(GenericHandler.exception, "Should only be handled by most specific");
    }

    /**
     * Escalation configured on the function is used before those of the composition.
     */
    @Test
    public void functionBeforeComposition() throws Throwable {
        assertEquals(List.of(), this.compile("functionBeforeComposition.yml"), "Should be no issue");
        assertSame(Thrower.FAILURE, GenericHandler.exception, "Should be handled by the function configuration");
        assertNull(SpecificHandler.exception, "Should only be handled by the function configuration");
    }

    /**
     * Escalation configured on the composition that nothing escalates is reported.
     */
    @Test
    public void compositionEscalationNotEscalated() throws Throwable {
        assertIssue(this.compile("notEscalated.yml"), "java.sql.SQLException");
    }

    /**
     * Misspelt escalation configured on the composition is reported.
     */
    @Test
    public void compositionEscalationUnknownType() throws Throwable {
        assertIssue(this.compile("unknownType.yml"), "java.io.IOExceptoin");
    }

    public static class Thrower {
        public static final FileNotFoundException FAILURE = new FileNotFoundException("TEST");

        public void service() throws FileNotFoundException {
            throw FAILURE;
        }
    }

    public static class GenericHandler {
        public static Exception exception = null;

        public void handle(@Parameter Exception exception) {
            GenericHandler.exception = exception;
        }
    }

    public static class SpecificHandler {
        public static Exception exception = null;

        public void handle(@Parameter Exception exception) {
            SpecificHandler.exception = exception;
        }
    }

    public static class Trigger {
        @Next("handle")
        public void trigger() {
        }
    }

    private static void assertIssue(List<String> issues, String escalationType) {
        assertEquals(1, issues.size(), "Incorrect number of issues: " + issues);
        assertTrue(issues.get(0).contains("Composition configures escalation " + escalationType), "Incorrect issue: " + issues);
    }

    /**
     * Compiles the composition and, if no issues, runs it.
     *
     * @param resourceName Name of the resource.
     * @return Descriptions of the issues.
     */
    private List<String> compile(String resourceName) throws Throwable {

        // Reset
        GenericHandler.exception = null;
        SpecificHandler.exception = null;

        // Capture the issues
        List<String> issues = new ArrayList<>();
        CompileOfficeFloor compiler = new CompileOfficeFloor();
        compiler.getOfficeFloorCompiler().setCompilerIssues(new AbstractCompilerIssues() {
            @Override
            protected void handleDefaultIssue(DefaultCompilerIssue issue) {
                StringBuilder description = new StringBuilder(issue.getIssueDescription());
                for (Throwable cause = issue.getCause(); cause != null; cause = cause.getCause()) {
                    description.append(" / ").append(cause.getMessage());
                }
                issues.add(description.toString());
            }
        });

        // Compile
        compiler.office((office) -> {
            ComposeArchitect architect = ComposeEmployer.employComposeArchitect(office.getOfficeArchitect(), office.getOfficeSourceContext());
            PropertyList properties = office.getOfficeSourceContext().createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            OfficeSectionInput input = architect.addComposition("compose", (composeContext) -> composeContext.getStartFunction(),
                    "escalation/" + resourceName, properties, ComposeConfiguration.class);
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
