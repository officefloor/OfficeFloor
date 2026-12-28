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

import lombok.Data;
import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeContext;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.compile.impl.issues.AbstractCompilerIssues;
import net.officefloor.compile.impl.issues.DefaultCompilerIssue;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ensures configuration that is not understood is reported, rather than ignored.
 */
public class ComposeUnknownConfigurationTest {

    /**
     * Misspelt key of a function (<code>nxt</code>) must not be dropped.
     */
    @Test
    public void unknownFunctionKey() throws Throwable {
        List<String> issues = this.compile("function.yml", null, null);
        assertIssue(issues, "nxt");
    }

    /**
     * Key of <code>composition</code> that nothing reads (<code>escalation</code>) must not be dropped.
     */
    @Test
    public void unknownCompositionKey() throws Throwable {
        List<String> issues = this.compile("composition.yml", null, null);
        assertIssue(issues, "escalation");
    }

    /**
     * Misspelt key within the content of a <code>composition</code> key must not be dropped.
     */
    @Test
    public void unknownCompositionContentKey() throws Throwable {
        List<String> issues = this.compile("content.yml", (context) -> {
            assertNull(context.getConfiguration("test", Config.class), "Should not load invalid content");
        }, null);
        assertIssue(issues, "nam");
    }

    /**
     * Key of <code>composition</code> read while sourcing the item is understood.
     */
    @Test
    public void compositionKeyReadWhileSourcing() throws Throwable {
        List<String> issues = this.compile("requested.yml", (context) -> {
            assertEquals("Daniel", context.getConfiguration("test", Config.class).getName(), "Incorrect content");
        }, null);
        assertEquals(List.of(), issues, "Should be no issue");
    }

    /**
     * Key of <code>composition</code> read after sourcing the item (as REST decoration does) is understood.
     */
    @Test
    public void compositionKeyReadAfterSourcing() throws Throwable {
        List<String> issues = this.compile("requested.yml", null, (context) -> {
            assertEquals("Daniel", context.getConfiguration("test", Config.class).getName(), "Incorrect content");
        });
        assertEquals(List.of(), issues, "Should be no issue");
    }

    @Data
    public static class Config {
        String name;
    }

    public static class Service {
        public void service() {
            // Nothing to service
        }
    }

    private static void assertIssue(List<String> issues, String unknownKey) {
        assertTrue(issues.stream().anyMatch((issue) -> issue.contains("\"" + unknownKey + "\"")),
                "Should have issue for " + unknownKey + " but was " + issues);
    }

    /**
     * Compiles the composition.
     *
     * @param resourceName  Name of the resource.
     * @param whileSourcing Run while sourcing the item. May be <code>null</code>.
     * @param afterSourcing Run after the composition is added. May be <code>null</code>.
     * @return Descriptions of the issues (including their causes).
     */
    private List<String> compile(String resourceName, Consumer<ComposeContext<ComposeConfiguration>> whileSourcing,
                                 Consumer<ComposeContext<ComposeConfiguration>> afterSourcing) throws Throwable {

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
            ComposeContext<ComposeConfiguration> context = architect.addComposition("compose", (composeContext) -> {
                if (whileSourcing != null) {
                    whileSourcing.accept(composeContext);
                }
                return composeContext;
            }, "unknown/" + resourceName, properties, ComposeConfiguration.class);
            if (afterSourcing != null) {
                afterSourcing.accept(context);
            }
        });
        try (OfficeFloor officeFloor = compiler.compileOfficeFloor()) {
            if (issues.isEmpty()) {
                assertNotNull(officeFloor, "Should compile");
            }
        }
        return issues;
    }

}
