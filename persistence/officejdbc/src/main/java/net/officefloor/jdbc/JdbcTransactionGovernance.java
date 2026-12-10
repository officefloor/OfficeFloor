/*-
 * #%L
 * JDBC Persistence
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

package net.officefloor.jdbc;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.governance.GovernanceContext;

/**
 * Transaction {@link Governance} over {@link Connection} instances of the
 * {@link ConnectionManagedObjectSource}.
 * <p>
 * The {@link ConnectionManagedObjectSource} turns off auto-commit, so the
 * {@link Connection} is always within a transaction. This {@link Governance}
 * commits (enforce) or rolls back (disregard) that transaction. JDBC then begins
 * a new transaction for any further use of the {@link Connection}.
 */
public class JdbcTransactionGovernance implements Governance<Connection, None> {

	/**
	 * Governed {@link Connection} instances.
	 */
	private final List<Connection> connections = new ArrayList<>(1);

	/*
	 * ===================== Governance =====================
	 */

	@Override
	public void governManagedObject(Connection connection, GovernanceContext<None> context) throws Throwable {

		// Ensure within transaction
		if (connection.getAutoCommit()) {
			connection.setAutoCommit(false);
		}

		// Govern the connection
		this.connections.add(connection);
	}

	@Override
	public void enforceGovernance(GovernanceContext<None> context) throws Throwable {
		try {
			for (Connection connection : this.connections) {
				connection.commit();
			}
		} finally {
			this.connections.clear();
		}
	}

	@Override
	public void disregardGovernance(GovernanceContext<None> context) throws Throwable {
		try {
			for (Connection connection : this.connections) {
				connection.rollback();
			}
		} finally {
			this.connections.clear();
		}
	}

}
