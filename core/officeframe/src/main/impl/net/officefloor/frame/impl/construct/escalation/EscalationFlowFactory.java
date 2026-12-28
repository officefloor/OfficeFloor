/*-
 * #%L
 * OfficeFrame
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

package net.officefloor.frame.impl.construct.escalation;

import java.util.Arrays;
import java.util.Comparator;

import net.officefloor.frame.api.build.OfficeFloorIssues;
import net.officefloor.frame.api.build.OfficeFloorIssues.AssetType;
import net.officefloor.frame.impl.construct.util.ConstructUtil;
import net.officefloor.frame.impl.execute.escalation.EscalationFlowImpl;
import net.officefloor.frame.internal.configuration.EscalationConfiguration;
import net.officefloor.frame.internal.configuration.ManagedFunctionReference;
import net.officefloor.frame.internal.structure.Asset;
import net.officefloor.frame.internal.structure.EscalationFlow;
import net.officefloor.frame.internal.structure.ManagedFunctionLocator;
import net.officefloor.frame.internal.structure.ManagedFunctionMetaData;
import net.officefloor.frame.internal.structure.OfficeMetaData;

/**
 * {@link EscalationFlowFactory} implementation.
 *
 * @author Daniel Sagenschneider
 */
public class EscalationFlowFactory {

	/**
	 * <p>
	 * {@link Comparator} to order the types of cause so that the more specific
	 * type is before its more generic super types.
	 * <p>
	 * A type is always deeper in the inheritance hierarchy than its super types,
	 * so ordering is deepest first. Types of the same depth can not handle each
	 * other, so are ordered by name to be deterministic.
	 */
	public static final Comparator<Class<?>> SPECIFIC_TO_GENERIC = (a, b) -> {
		int depthComparison = Integer.compare(getInheritanceDepth(b), getInheritanceDepth(a));
		return (depthComparison != 0) ? depthComparison : a.getName().compareTo(b.getName());
	};

	/**
	 * Obtains the depth of the type in its inheritance hierarchy.
	 * 
	 * @param type Type.
	 * @return Number of super {@link Class} instances to the type.
	 */
	private static int getInheritanceDepth(Class<?> type) {
		int depth = 0;
		for (Class<?> superType = type.getSuperclass(); superType != null; superType = superType.getSuperclass()) {
			depth++;
		}
		return depth;
	}

	/**
	 * Sorts the {@link EscalationFlow} instances so the first
	 * {@link EscalationFlow} able to handle a failure is the most specific to the
	 * failure. This is regardless of the order they are configured.
	 * 
	 * @param escalations {@link EscalationFlow} instances to sort. Entries not
	 *                    able to be created (<code>null</code>) are sorted last.
	 */
	public static void sortSpecificToGeneric(EscalationFlow[] escalations) {
		Arrays.sort(escalations, Comparator.nullsLast(
				(a, b) -> SPECIFIC_TO_GENERIC.compare(a.getTypeOfCause(), b.getTypeOfCause())));
	}

	/**
	 * {@link OfficeMetaData}.
	 */
	private final OfficeMetaData officeMetaData;

	/**
	 * Instantiate.
	 * 
	 * @param officeMetaData
	 *            {@link OfficeMetaData}.
	 */
	public EscalationFlowFactory(OfficeMetaData officeMetaData) {
		this.officeMetaData = officeMetaData;
	}

	/**
	 * Creates the {@link EscalationFlow} instances.
	 * 
	 * @param configurations
	 *            {@link EscalationConfiguration} instances.
	 * @param assetType
	 *            {@link AssetType}.
	 * @param assetName
	 *            Name of the {@link Asset}.
	 * @param issues
	 *            {@link OfficeFloorIssues}.
	 * @return {@link EscalationFlow} instances.
	 */
	public EscalationFlow[] createEscalationFlows(EscalationConfiguration[] configurations, AssetType assetType,
			String assetName, OfficeFloorIssues issues) {

		// Obtain the function locator
		ManagedFunctionLocator functionLocator = this.officeMetaData.getManagedFunctionLocator();

		// Create the escalation flows
		EscalationFlow[] escalations = new EscalationFlow[configurations.length];
		for (int i = 0; i < escalations.length; i++) {
			EscalationConfiguration escalationConfiguration = configurations[i];

			// Obtain the type of cause
			Class<? extends Throwable> typeOfCause = escalationConfiguration.getTypeOfCause();
			if (typeOfCause == null) {
				issues.addIssue(assetType, assetName, "No escalation type for escalation index " + i);
				return null; // no escalation type
			}

			// Obtain the escalation handler
			ManagedFunctionReference escalationReference = escalationConfiguration.getManagedFunctionReference();
			if (escalationReference == null) {
				issues.addIssue(assetType, assetName, "No function referenced for escalation index " + i);
				return null; // no escalation handler referenced
			}
			ManagedFunctionMetaData<?, ?> escalationFunctionMetaData = ConstructUtil.getFunctionMetaData(
					escalationReference, functionLocator, issues, assetType, assetName, "escalation index " + i);
			if (escalationFunctionMetaData == null) {
				return null; // no escalation handler
			}

			// Create and add the escalation
			escalations[i] = new EscalationFlowImpl(typeOfCause, escalationFunctionMetaData);
		}

		// Sort so the most specific escalation handles the failure
		sortSpecificToGeneric(escalations);

		// Return the escalation flows
		return escalations;
	}

}
