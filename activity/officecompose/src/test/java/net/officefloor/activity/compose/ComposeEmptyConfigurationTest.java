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
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensure empty configuration is reported, rather than failing with a {@link NullPointerException}.
 */
public class ComposeEmptyConfigurationTest {

    /**
     * Empty file is reported.
     */
    @Test
    public void emptyFile() throws Throwable {
        assertIssue(this.compile("emptyFile.yml"), "No content to map");
    }

    /**
     * File with only comments is reported.
     */
    @Test
    public void commentOnly() throws Throwable {
        assertIssue(this.compile("commentOnly.yml"), "No content to map");
    }

    /**
     * Function with no configuration is reported.
     */
    @Test
    public void emptyFunction() throws Throwable {
        assertIssue(this.compile("emptyFunction.yml"), "Function function has no configuration");
    }

    /**
     * Function with none of class, procedure or source is reported.
     */
    @Test
    public void noKind() throws Throwable {
        assertIssue(this.compile("noKind.yml"), "Function function must configure one of class, procedure or source");
    }

    /**
     * Empty composition is the same as none.
     */
    @Test
    public void emptyComposition() throws Throwable {
        assertEquals(List.of(), this.compile("emptyComposition.yml"), "Should be no issue");
        assertEquals(List.of("service"), invoked, "Should run");
    }

    /**
     * Empty keys of a function are the same as not configuring them.
     */
    @Test
    public void emptyKeys() throws Throwable {
        assertEquals(List.of(), this.compile("emptyKeys.yml"), "Should be no issue");
        assertEquals(List.of("service"), invoked, "Should run");
    }

    private static final List<String> invoked = new ArrayList<>();

    public static class Service {
        public void service() {
            invoked.add("service");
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
        assertTrue(!issues.get(0).contains("NullPointerException") && !issues.get(0).contains("null"), "Should not be null failure: " + issues);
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
                    "empty/" + resourceName, properties, ComposeConfiguration.class);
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
