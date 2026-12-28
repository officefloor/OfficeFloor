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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

import net.officefloor.compile.managedfunction.ManagedFunctionObjectType;
import net.officefloor.compile.managedfunction.ManagedFunctionType;
import net.officefloor.compile.spi.office.AugmentedFunctionObject;
import net.officefloor.compile.spi.office.ManagedFunctionAugmentor;
import net.officefloor.compile.spi.office.ManagedFunctionAugmentorContext;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeManagedObject;
import net.officefloor.compile.spi.office.extension.OfficeExtensionContext;
import net.officefloor.compile.spi.office.extension.OfficeExtensionService;
import net.officefloor.compile.spi.office.extension.OfficeExtensionServiceFactory;
import net.officefloor.frame.api.function.ManagedFunction;
import net.officefloor.frame.api.source.ServiceContext;
import net.officefloor.frame.internal.structure.ManagedObjectScope;

/**
 * {@link OfficeExtensionService} for {@link Var}.
 * 
 * @author Daniel Sagenschneider
 */
public class VariableOfficeExtensionService implements OfficeExtensionService, OfficeExtensionServiceFactory {

	/**
	 * Context logic.
	 */
	@FunctionalInterface
	public static interface ContextLogic<R, T extends Throwable> {

		/**
		 * Logic.
		 * 
		 * @return Result.
		 * @throws T Possible failure.
		 */
		R run() throws T;
	}

	/**
	 * {@link ThreadLocal} decorators for variables.
	 */
	private static final ThreadLocal<Map<String, Consumer<Var<?>>>> threadLocalDecorators = new ThreadLocal<>();

	/**
	 * Runs within context.
	 * 
	 * @param <R>        Return type.
	 * @param <T>        Throwable type.
	 * @param decorators {@link Map} of decorators by variable name.
	 * @param logic      {@link ContextLogic}.
	 * @return Result of the logic.
	 * @throws T Possible failure.
	 */
	public static <R, T extends Throwable> R runInContext(Map<String, Consumer<Var<?>>> decorators,
			ContextLogic<R, T> logic) throws T {
		threadLocalDecorators.set(decorators);
		try {
			return logic.run();
		} finally {
			threadLocalDecorators.remove();
		}
	}

	/*
	 * ======================== OfficeExtensionService ==========================
	 */

	@Override
	public OfficeExtensionService createService(ServiceContext context) throws Throwable {
		return this;
	}

	@Override
	public void extendOffice(OfficeArchitect officeArchitect, OfficeExtensionContext context) throws Exception {

		// Augment for the variable
		VariableManagedFunctionAugmentor augmentor = new VariableManagedFunctionAugmentor(officeArchitect);
		officeArchitect.addManagedFunctionAugmentor(augmentor);

		// Ensure the variables read are written
		officeArchitect.addOfficeCompletionExplorer(augmentor::checkVariablesWritten);
	}

	/**
	 * {@link ManagedFunctionAugmentor} for the {@link Var}.
	 */
	private static class VariableManagedFunctionAugmentor implements ManagedFunctionAugmentor {

		/**
		 * {@link OfficeArchitect}.
		 */
		private final OfficeArchitect office;

		/**
		 * {@link Var} fields for the application.
		 */
		private final Map<String, OfficeManagedObject> variables = new HashMap<>();

		/**
		 * {@link VariableUse} by variable name.
		 */
		private final Map<String, VariableUse> uses = new HashMap<>();

		/**
		 * Instantiate.
		 * 
		 * @param office {@link OfficeArchitect}.
		 */
		private VariableManagedFunctionAugmentor(OfficeArchitect office) {
			this.office = office;
		}

		/*
		 * ===================== ManagedFunctionAugmentor =======================
		 */

		@Override
		public void augmentManagedFunction(ManagedFunctionAugmentorContext context) {

			// Obtain the variable decorators
			Map<String, Consumer<Var<?>>> decorators = threadLocalDecorators.get();

			// Load any variables
			ManagedFunctionType<?, ?> functionType = context.getManagedFunctionType();
			NEXT_OBJECT: for (ManagedFunctionObjectType<?> objectType : functionType.getObjectTypes()) {

				// Determine if variable
				String variableName = VariableAnnotation.extractPossibleVariableName(objectType);
				if (variableName == null) {
					continue NEXT_OBJECT; // not variable
				}

				// Capture the use of the variable
				VariableAnnotation annotation = objectType.getAnnotation(VariableAnnotation.class);
				VariableUse use = this.uses.computeIfAbsent(variableName,
						(name) -> new VariableUse(annotation.getVariableType()));
				if (annotation.isRead()) {
					use.readers.add(context.getManagedFunctionName());
				}
				if (annotation.isWrite()) {
					use.isWritten = true;
				}

				// Obtain the object
				AugmentedFunctionObject parameter = context.getFunctionObject(objectType.getObjectName());

				// Include the variable
				OfficeManagedObject variable = this.variables.get(variableName);
				if (variable == null) {

					// Obtain the possible decorator
					Consumer<Var<?>> decorator = (decorators == null) ? null : decorators.get(variableName);
					if (decorator != null) {
						use.isWritten = true; // available externally, so may be written there
					}

					// Create the variable source
					@SuppressWarnings({ "unchecked", "rawtypes" })
					VariableManagedObjectSource<?> mos = new VariableManagedObjectSource(decorator);

					// Create the variable
					String moVariableName = VariableManagedObjectSource.VARIABLE_NAME_PREFIX + variableName;
					variable = this.office.addOfficeManagedObjectSource(moVariableName, mos)
							.addOfficeManagedObject(variableName, ManagedObjectScope.THREAD);

					// Register the variable (for expected re-use)
					this.variables.put(variableName, variable);
				}

				// Link variable
				context.link(parameter, variable);
			}
		}

		/**
		 * Ensures each variable that is read is also written, as otherwise the read is
		 * always <code>null</code>.
		 */
		private void checkVariablesWritten() {

			// Check the variables (in deterministic order)
			for (String variableName : new TreeSet<>(this.uses.keySet())) {
				VariableUse use = this.uses.get(variableName);
				if (use.isWritten || use.readers.isEmpty()) {
					continue; // written, or not read
				}

				// Find the written variables likely intended (same qualifier or same type)
				String qualifier = use.getQualifier(variableName);
				Set<String> likelyVariableNames = new TreeSet<>();
				this.uses.forEach((writtenName, writtenUse) -> {
					if (writtenUse.isWritten && (qualifier.equals(writtenUse.getQualifier(writtenName))
							|| use.type.equals(writtenUse.type))) {
						likelyVariableNames.add(writtenName);
					}
				});

				// Not written
				this.office.addIssue("Variable " + variableName + " is read by " + String.join(", ", use.readers)
						+ " but nothing writes it" + (likelyVariableNames.isEmpty() ? ""
								: " (variables written: " + String.join(", ", likelyVariableNames) + ")"));
			}
		}
	}

	/**
	 * Use of a variable.
	 */
	private static class VariableUse {

		/**
		 * Type of the variable.
		 */
		private final String type;

		/**
		 * Names of the {@link ManagedFunction} instances reading the variable.
		 */
		private final Set<String> readers = new TreeSet<>();

		/**
		 * Indicates if the variable is written.
		 */
		private boolean isWritten = false;

		/**
		 * Instantiate.
		 * 
		 * @param type Type of the variable.
		 */
		private VariableUse(String type) {
			this.type = type;
		}

		/**
		 * Obtains the qualifier part of the variable name.
		 * 
		 * @param variableName Name of the variable.
		 * @return Qualifier part of the variable name. Empty if not qualified.
		 */
		private String getQualifier(String variableName) {
			return variableName.endsWith(this.type)
					? variableName.substring(0, variableName.length() - this.type.length())
					: variableName;
		}
	}

}
