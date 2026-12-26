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
import net.officefloor.frame.api.manage.OfficeFloor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures a key configured twice is reported, rather than the last one silently winning.
 */
public class ComposeDuplicateConfigurationTest {

    /**
     * Function configured twice.
     */
    @Test
    public void duplicateFunction() throws Throwable {
        assertIssue(this.compile("function.yml"), "other");
    }

    /**
     * Key of a function configured twice.
     */
    @Test
    public void duplicateFunctionKey() throws Throwable {
        assertIssue(this.compile("key.yml"), "class");
    }

    /**
     * Key of a mapping (escalation to its handler) configured twice.
     */
    @Test
    public void duplicateMappingKey() throws Throwable {
        assertIssue(this.compile("mapping.yml"), "java.io.IOException");
    }

    public static class Service {
        public void service() {
            // Nothing to service
        }
    }

    public static class Other {
        public void other() {
            // Nothing to service
        }
    }

    private static void assertIssue(List<String> issues, String duplicateKey) {
        assertTrue(issues.stream().anyMatch((issue) -> issue.contains("Duplicate") && issue.contains("\"" + duplicateKey + "\"")),
                "Should have issue for duplicate " + duplicateKey + " but was " + issues);
    }

    /**
     * Compiles the composition.
     *
     * @param resourceName  Name of the resource.
     * @return Descriptions of the issues (including their causes).
     */
    private List<String> compile(String resourceName) throws Throwable {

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
            architect.addComposition("compose", (composeContext) -> composeContext, "duplicate/" + resourceName, properties, ComposeConfiguration.class);
        });
        try (OfficeFloor officeFloor = compiler.compileOfficeFloor()) {
            if (issues.isEmpty()) {
                assertNotNull(officeFloor, "Should compile");
            }
        }
        return issues;
    }

}
