/*-
 * #%L
 * JPA Persistence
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

package net.officefloor.jpa;

import jakarta.persistence.EntityManager;
import net.officefloor.compile.spi.governance.source.GovernanceSource;
import net.officefloor.compile.spi.governance.source.impl.AbstractGovernanceSource;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.build.None;
import net.officefloor.frame.internal.structure.Flow;

/**
 * {@link GovernanceSource} providing transaction {@link Governance} over the
 * {@link EntityManager} instances of {@link JpaManagedObjectSource}.
 * <p>
 * The transaction commits when flow leaves the governed functions normally, and
 * rolls back when an escalation is handled outside the governed functions.
 * Without this {@link Governance}, the {@link EntityManager} commits when the
 * {@link Flow} completes, regardless of escalations.
 */
public class JpaTransactionGovernanceSource extends AbstractGovernanceSource<EntityManager, None> {

	/*
	 * ================== GovernanceSource ======================
	 */

	@Override
	protected void loadSpecification(SpecificationContext context) {
		// no specification
	}

	@Override
	protected void loadMetaData(MetaDataContext<EntityManager, None> context) throws Exception {
		context.setExtensionInterface(EntityManager.class);
		context.setGovernanceFactory(() -> new JpaTransactionGovernance());
	}

}
