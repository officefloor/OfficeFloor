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

package net.officefloor.compile.spi.office;

import net.officefloor.compile.properties.PropertyConfigurable;
import net.officefloor.frame.api.administration.Administration;
import net.officefloor.frame.api.manage.Office;

/**
 * {@link Administration} within the {@link Office}.
 * 
 * @author Daniel Sagenschneider
 */
public interface OfficeAdministration extends PropertyConfigurable, OfficeResponsibility {

	/**
	 * Obtains the name of this {@link OfficeAdministration}.
	 * 
	 * @return Name of this {@link OfficeAdministration}.
	 */
	String getOfficeAdministrationName();

	/**
	 * Administers the {@link AdministerableManagedObject}.
	 * 
	 * @param managedObject {@link AdministerableManagedObject} to be administered.
	 */
	void administerManagedObject(AdministerableManagedObject managedObject);

	/**
	 * Enables auto-wiring the {@link AdministerableManagedObject} instances.
	 */
	void enableAutoWireExtensions();

	/**
	 * Obtains the {@link OfficeAdministrationFlow} to link the handling of the
	 * flow.
	 * 
	 * @param flowName Name of the flow of the {@link Administration}.
	 * @return {@link OfficeAdministrationFlow}.
	 */
	OfficeAdministrationFlow getOfficeAdministrationFlow(String flowName);

	/**
	 * Obtains the {@link OfficeAdministrationEscalation} to link the handling of
	 * the escalation.
	 * 
	 * @param escalationType Type of escalation from the {@link Administration}.
	 * @return {@link OfficeAdministrationEscalation}.
	 */
	OfficeAdministrationEscalation getOfficeAdministrationEscalation(String escalationType);

	/**
	 * Links the {@link OfficeGovernance} the {@link Administration} is to manage.
	 * 
	 * @param governanceName Name of the governance as identified by the
	 *                       {@link Administration}.
	 * @param governance     {@link OfficeGovernance}.
	 */
	void linkGovernance(String governanceName, OfficeGovernance governance);
}
