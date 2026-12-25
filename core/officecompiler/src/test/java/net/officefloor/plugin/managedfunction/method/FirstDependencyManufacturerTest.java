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

package net.officefloor.plugin.managedfunction.method;

import java.util.logging.Logger;

import net.officefloor.compile.test.managedfunction.clazz.MethodManagedFunctionBuilderUtil;
import net.officefloor.frame.test.OfficeFrameTestCase;
import net.officefloor.plugin.clazz.Property;
import net.officefloor.plugin.clazz.dependency.ClassDependencyManufacturer;

/**
 * Ensure when more than one {@link ClassDependencyManufacturer} provides for a
 * parameter, the first in the services listing is used (not the last).
 */
public class FirstDependencyManufacturerTest extends OfficeFrameTestCase {

	/**
	 * {@link Logger} is listed before {@link Property}, so the {@link Logger} is
	 * to be injected.
	 */
	public void testFirstManufacturerUsed() {
		FirstSection.logger = null;
		MethodManagedFunctionBuilderUtil.runMethod(new FirstSection(), "method", (context) -> {
			// no type, as inject logger
		}, (type) -> {
			// no type
		}, "property", "VALUE");
		assertNotNull("Should inject logger", FirstSection.logger);
	}

	public static class FirstSection {

		private static Object logger;

		public void method(@Property("property") Logger logger) {
			FirstSection.logger = logger;
		}
	}

}
