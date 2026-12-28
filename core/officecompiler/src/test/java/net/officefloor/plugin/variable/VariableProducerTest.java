/*-
 * #%L
 * OfficeCompiler
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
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

package net.officefloor.plugin.variable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import net.officefloor.compile.impl.issues.AbstractCompilerIssues;
import net.officefloor.compile.impl.issues.DefaultCompilerIssue;
import net.officefloor.compile.test.officefloor.CompileOfficeFloor;
import net.officefloor.frame.api.manage.OfficeFloor;

/**
 * Ensures a variable that is read has something that writes it, as otherwise
 * the read is always <code>null</code>.
 * 
 * @author Daniel Sagenschneider
 */
public class VariableProducerTest {

	/**
	 * {@link Val} with nothing writing the variable.
	 */
	@Test
	public void valWithoutWriter() throws Exception {
		List<String> issues = this.compile(false, ValOnly.class);
		assertIssue(issues, "java.lang.String", "SECTION0.read");
	}

	public static class ValOnly {
		public void read(@Val String value) {
		}
	}

	/**
	 * {@link In} with nothing writing the variable.
	 */
	@Test
	public void inWithoutWriter() throws Exception {
		List<String> issues = this.compile(false, InOnly.class);
		assertIssue(issues, "java.lang.String", "SECTION0.read");
	}

	public static class InOnly {
		public void read(In<String> value) {
		}
	}

	/**
	 * Written as one type but read as another, so are different variables.
	 */
	@Test
	public void writtenAsDifferentType() throws Exception {
		List<String> issues = this.compile(false, WriteInteger.class, ReadLong.class);
		assertIssue(issues, "java.lang.Long", "SECTION1.read");
		assertTrue(issues.get(0).contains("java.lang.Integer"),
				"Should indicate the variable that is written: " + issues);
	}

	public static class WriteInteger {
		public void write(Out<Integer> value) {
		}
	}

	public static class ReadLong {
		public void read(@Val Long value) {
		}
	}

	/**
	 * Primitive is the same variable as its boxed type.
	 */
	@Test
	public void writtenByOut() throws Exception {
		assertEquals(List.of(), this.compile(false, WriteInteger.class, ReadInt.class), "Should be no issue");
	}

	public static class ReadInt {
		public void read(@Val int value) {
		}
	}

	/**
	 * {@link Var} may write the variable.
	 */
	@Test
	public void writtenByVar() throws Exception {
		assertEquals(List.of(), this.compile(false, VarString.class, ValOnly.class, InOnly.class),
				"Should be no issue");
	}

	public static class VarString {
		public void write(Var<String> value) {
		}
	}

	/**
	 * Variable made available outside the functions (may be written there).
	 */
	@Test
	public void writtenExternally() throws Exception {
		assertEquals(List.of(), this.compile(true, ValOnly.class), "Should be no issue");
	}

	private static void assertIssue(List<String> issues, String variableName, String functionName) {
		assertEquals(1, issues.size(), "Incorrect number of issues: " + issues);
		String issue = issues.get(0);
		assertTrue(issue.contains("Variable " + variableName + " is read") && issue.contains(functionName),
				"Incorrect issue: " + issue);
	}

	/**
	 * Compiles the sections.
	 * 
	 * @param isExternalString Whether the {@link String} variable is made available
	 *                         externally.
	 * @param sectionClasses   Section classes.
	 * @return Descriptions of the issues.
	 */
	private List<String> compile(boolean isExternalString, Class<?>... sectionClasses) throws Exception {
		List<String> issues = new ArrayList<>();
		CompileOfficeFloor compiler = new CompileOfficeFloor();
		compiler.getOfficeFloorCompiler().setCompilerIssues(new AbstractCompilerIssues() {
			@Override
			protected void handleDefaultIssue(DefaultCompilerIssue issue) {
				issues.add(issue.getIssueDescription());
			}
		});
		compiler.office((office) -> {
			for (int i = 0; i < sectionClasses.length; i++) {
				office.addSection("SECTION" + i, sectionClasses[i]);
			}
			if (isExternalString) {
				office.variable(null, String.class, (variable) -> {
				});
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
