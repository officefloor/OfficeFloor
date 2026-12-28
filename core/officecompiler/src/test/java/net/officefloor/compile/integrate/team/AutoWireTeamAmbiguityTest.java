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

package net.officefloor.compile.integrate.team;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.officefloor.compile.impl.issues.AbstractCompilerIssues;
import net.officefloor.compile.impl.issues.DefaultCompilerIssue;
import net.officefloor.compile.spi.officefloor.OfficeFloorDeployer;
import net.officefloor.compile.spi.officefloor.OfficeFloorTeam;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;
import net.officefloor.frame.api.team.Team;
import net.officefloor.frame.impl.spi.team.OnePersonTeamSource;
import net.officefloor.frame.internal.structure.ManagedObjectScope;

/**
 * Ensure auto-wiring a {@link Team} that matches more than one {@link Team} is
 * reported, rather than silently assigning no {@link Team}.
 */
public class AutoWireTeamAmbiguityTest {

	/**
	 * Ensure the one matching {@link Team} is used.
	 */
	@Test
	public void singleTeam() throws Throwable {
		assertEquals(List.of(), this.compile(SingleService.class, true), "Should be no issue");
		assertNotNull(SingleService.thread, "Should run");
		assertNotSame(Thread.currentThread(), SingleService.thread, "Should run with the team");
	}

	/**
	 * Ensure more than one matching {@link Team} is reported.
	 */
	@Test
	public void ambiguousTeams() throws Throwable {
		List<String> issues = this.compile(AmbiguousService.class, true);
		assertEquals(1, issues.size(), "Incorrect number of issues: " + issues);
		assertTrue(issues.get(0).contains("matching multiple targets"), "Incorrect issue: " + issues);
	}

	/**
	 * Ensure no matching {@link Team} is not an issue.
	 */
	@Test
	public void noTeam() throws Throwable {
		assertEquals(List.of(), this.compile(AmbiguousService.class, false), "Should be no issue");
		assertEquals(Thread.currentThread(), AmbiguousService.thread, "Should run with the invoking thread");
	}

	public static class ObjectA {
	}

	public static class ObjectB {
	}

	public static class SingleService {
		private static volatile Thread thread = null;

		public void service(ObjectA a) {
			thread = Thread.currentThread();
		}
	}

	public static class AmbiguousService {
		private static volatile Thread thread = null;

		public void service(ObjectA a, ObjectB b) {
			thread = Thread.currentThread();
		}
	}

	/**
	 * Compiles and, if no issues, runs the service.
	 *
	 * @param sectionClass Section {@link Class}.
	 * @param isTeams      Whether to add the {@link Team} instances.
	 * @return Descriptions of the issues.
	 */
	private List<String> compile(Class<?> sectionClass, boolean isTeams) throws Throwable {

		// Reset
		SingleService.thread = null;
		AmbiguousService.thread = null;

		// Capture the issues
		List<String> issues = new ArrayList<>();
		CompileOfficeFloor compiler = new CompileOfficeFloor();
		compiler.getOfficeFloorCompiler().setCompilerIssues(new AbstractCompilerIssues() {
			@Override
			protected void handleDefaultIssue(DefaultCompilerIssue issue) {
				issues.add(issue.getIssueDescription());
			}
		});

		// Compile
		compiler.officeFloor((context) -> {
			OfficeFloorDeployer deployer = context.getOfficeFloorDeployer();
			deployer.enableAutoWireTeams();
			if (isTeams) {
				OfficeFloorTeam teamA = deployer.addTeam("TEAM_A", OnePersonTeamSource.class.getName());
				teamA.addTypeQualification(null, ObjectA.class.getName());
				OfficeFloorTeam teamB = deployer.addTeam("TEAM_B", OnePersonTeamSource.class.getName());
				teamB.addTypeQualification(null, ObjectB.class.getName());
			}
		});
		compiler.office((context) -> {
			context.getOfficeArchitect().enableAutoWireTeams();
			context.addManagedObject("A", ObjectA.class, ManagedObjectScope.THREAD);
			context.addManagedObject("B", ObjectB.class, ManagedObjectScope.THREAD);
			context.addSection("SECTION", sectionClass);
		});
		try (OfficeFloor officeFloor = compiler.compileOfficeFloor()) {
			if (issues.isEmpty()) {
				assertNotNull(officeFloor, "Should compile");
				officeFloor.openOfficeFloor();
				CompileOfficeFloor.invokeProcess(officeFloor, "SECTION.service", null);
			}
		}
		return issues;
	}

}
