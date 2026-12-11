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

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.governance.GovernanceContext;

/**
 * Transaction {@link Governance} over {@link EntityManager} instances of the
 * {@link JpaManagedObjectSource}.
 * <p>
 * The {@link JpaManagedObjectSource} begins the transaction when the
 * {@link EntityManager} is loaded. This {@link Governance} commits (enforce) or
 * rolls back (disregard) that transaction, then begins a new transaction for any
 * further use of the {@link EntityManager}.
 */
public class JpaTransactionGovernance implements Governance<EntityManager, None> {

	/**
	 * Governed {@link EntityManager} instances.
	 */
	private final List<EntityManager> entityManagers = new ArrayList<>(1);

	/*
	 * ===================== Governance =====================
	 */

	@Override
	public void governManagedObject(EntityManager entityManager, GovernanceContext<None> context) throws Throwable {

		// Ensure within transaction (may have been completed by previous governance)
		EntityTransaction transaction = entityManager.getTransaction();
		if (!transaction.isActive()) {
			transaction.begin();
		}

		// Govern the entity manager
		this.entityManagers.add(entityManager);
	}

	@Override
	public void enforceGovernance(GovernanceContext<None> context) throws Throwable {
		try {
			for (EntityManager entityManager : this.entityManagers) {
				EntityTransaction transaction = entityManager.getTransaction();
				if (transaction.getRollbackOnly()) {
					transaction.rollback();
				} else {
					transaction.commit();
				}
				transaction.begin(); // further use of entity manager
			}
		} finally {
			this.entityManagers.clear();
		}
	}

	@Override
	public void disregardGovernance(GovernanceContext<None> context) throws Throwable {
		try {
			for (EntityManager entityManager : this.entityManagers) {
				EntityTransaction transaction = entityManager.getTransaction();
				if (transaction.isActive()) {
					transaction.rollback();
				}
				entityManager.clear(); // discard changes held in persistence context
				transaction.begin(); // further use of entity manager
			}
		} finally {
			this.entityManagers.clear();
		}
	}

}
