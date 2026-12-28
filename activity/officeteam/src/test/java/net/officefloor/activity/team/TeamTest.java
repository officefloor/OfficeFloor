/*-
 * #%L
 * Team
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

package net.officefloor.activity.team;

import net.officefloor.activity.team.build.TeamDeployer;
import net.officefloor.activity.team.build.TeamEmployer;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.officefloor.DeployedOffice;
import net.officefloor.compile.spi.officefloor.OfficeFloorDeployer;
import net.officefloor.compile.spi.officefloor.source.OfficeFloorSourceContext;
import net.officefloor.compile.test.officefloor.CompileOfficeExtension;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.source.TestSource;
import net.officefloor.frame.api.team.Job;
import net.officefloor.frame.api.team.Team;
import net.officefloor.frame.api.team.source.TeamSourceContext;
import net.officefloor.frame.api.team.source.impl.AbstractTeamSource;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.MockTestSupport;
import net.officefloor.frame.test.TestSupportExtension;
import net.officefloor.plugin.clazz.Qualified;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(TestSupportExtension.class)
public class TeamTest {

    private final MockTestSupport mocks = new MockTestSupport();

    @Test
    public void enableOfficeAutoWireTeamsWhenTeamsConfigured() throws Exception {
        OfficeArchitect architect = this.mocks.createMock(OfficeArchitect.class);
        architect.enableAutoWireTeams();
        this.mocks.replayMockObjects();

        TeamEmployer.enableOfficeAutoWireTeams("officefloor/teams", architect);

        this.mocks.verifyMockObjects();
    }

    @Test
    public void enableOfficeAutoWireTeamsWhenNoTeamsConfigured() throws Exception {
        OfficeArchitect architect = this.mocks.createMock(OfficeArchitect.class);
        // no expectations — enableAutoWireTeams must not be called
        this.mocks.replayMockObjects();

        TeamEmployer.enableOfficeAutoWireTeams("officefloor/no-teams", architect);

        this.mocks.verifyMockObjects();
    }

    @Test
    public void simple() throws Throwable {
        SimpleSection.invokedThread = null;
        this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeam("simple", "officefloor/teams/simple.yml", properties));
        this.assertSimple();
    }

    private void assertSimple() {
        assertNotSame(Thread.currentThread(), SimpleSection.invokedThread, "Should be different thread");
        assertEquals("thread_simple", SimpleSection.invokedThread.getName(), "Incorrect thread invoked");
    }

    public static class SimpleSection {
        public static volatile Thread invokedThread = null;

        public void service(SimpleObject dependency) {
            SimpleSection.invokedThread = Thread.currentThread();
        }
    }

    public static class SimpleObject {
    }

    /**
     * Misspelt key (<code>teamsize</code>) must not be dropped.
     */
    @Test
    public void unknownKey() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeam("simple", "officefloor/invalid/unknown-key.yml", properties)));
        assertTrue(failure.getMessage().contains("\"teamsize\""), "Incorrect failure: " + failure.getMessage());
    }

    /**
     * Empty team file must be reported (not a {@link NullPointerException}).
     */
    @Test
    public void emptyFile() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeam("simple", "officefloor/invalid/empty.yml", properties)));
        assertTrue(String.valueOf(failure.getMessage()).contains("officefloor/invalid/empty.yml"), "Incorrect failure: " + failure);
    }

    /**
     * Team without <code>source</code> must be reported.
     */
    @Test
    public void noSource() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeam("simple", "officefloor/invalid/no-source.yml", properties)));
        assertTrue(String.valueOf(failure.getMessage()).contains("Must configure source for team simple"), "Incorrect failure: " + failure);
    }

    /**
     * Key configured twice (<code>thread.name</code>) must not have the last one silently win.
     */
    @Test
    public void duplicateKey() {
        Throwable failure = assertThrows(Throwable.class, () -> this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeam("simple", "officefloor/invalid/duplicate-key.yml", properties)));
        assertTrue(failure.getMessage().contains("Duplicate") && failure.getMessage().contains("\"thread.name\""), "Incorrect failure: " + failure.getMessage());
    }

    @Test
    public void qualified() throws Throwable {
        QualifiedSection.invokedThread = null;
        this.doTest(QualifiedSection.class,
                (office) -> office.addManagedObject("qualified", QualifiedObject.class, ManagedObjectScope.THREAD).addTypeQualification("qualified", QualifiedObject.class.getName()),
                (deployer, properties) -> deployer.addTeam("qualified", "officefloor/teams/qualified.yml", properties));
        assertNotSame(Thread.currentThread(), QualifiedSection.invokedThread, "Should be different thread");
        assertEquals("thread_qualified", QualifiedSection.invokedThread.getName(), "Incorrect thread invoked");
    }

    public static class QualifiedSection {
        public static volatile Thread invokedThread = null;

        public void service(@Qualified("qualified") QualifiedObject dependency) {
            QualifiedSection.invokedThread = Thread.currentThread();
        }
    }

    public static class QualifiedObject {
    }

    @Test
    public void directory() throws Throwable {
        this.doTest(SimpleSection.class,
                (office) -> office.addManagedObject("simple", SimpleObject.class, ManagedObjectScope.THREAD),
                (deployer, properties) -> deployer.addTeams("officefloor/teams", properties));
        this.assertSimple();
    }

    @FunctionalInterface
    protected interface SetupOfficeFloorTeams {
        void setup(TeamDeployer deployer, PropertyList properties) throws Exception;
    }

    private void doTest(Class<?> sectionClass, CompileOfficeExtension setupObjects, SetupOfficeFloorTeams officeFloorSetup) throws Throwable {

        // Undertake test
        CompileOfficeFloor compile = new CompileOfficeFloor();
        compile.office((office) -> {
            office.addSection("SECTION", sectionClass);

            office.getOfficeArchitect().enableAutoWireTeams();
        });
        compile.office(setupObjects);
        compile.officeFloor((officeFloor) -> {
            OfficeFloorDeployer deployer = officeFloor.getOfficeFloorDeployer();
            OfficeFloorSourceContext sourceContext = officeFloor.getOfficeFloorSourceContext();
            DeployedOffice deployedOffice = officeFloor.getDeployedOffice();

            TeamDeployer teamDeployer = TeamEmployer.employTeamDeployer(deployer, sourceContext, deployedOffice);

            // Setup
            PropertyList properties = sourceContext.createPropertyList();
            properties.addProperty("TestClass").setValue(this.getClass().getName());
            officeFloorSetup.setup(teamDeployer, properties);
        });

        try (OfficeFloor officeFloor = compile.compileAndOpenOfficeFloor()) {

            // Invoke the function for testing
            CompileOfficeFloor.invokeProcess(officeFloor, "SECTION.service", null);
        }
    }

    @TestSource
    public static class MockTeamSource extends AbstractTeamSource {

        @Override
        protected void loadSpecification(SpecificationContext context) {
        }

        @Override
        public Team createTeam(TeamSourceContext context) throws Exception {
            String threadName = context.getProperty("thread.name");
            return new Team() {
                @Override
                public void startWorking() {
                }

                @Override
                public void assignJob(Job job) throws Exception {
                    new Thread(job::run, threadName).start();
                }

                @Override
                public void stopWorking() {
                }
            };
        }
    }

}
