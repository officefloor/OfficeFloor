package net.officefloor.tutorial.backgroundhttpserver;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

import net.officefloor.plugin.section.clazz.Parameter;
import net.officefloor.plugin.variable.Out;
import net.officefloor.plugin.managedobject.poll.StatePollContext;

/**
 * Deletes the expired vouchers.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class DeleteExpiredVouchers {

	public StatePollContext<CleanUp> delete(@Parameter StatePollContext<CleanUp> poll, Connection connection,
			Out<CleanUp> cleanUp) throws SQLException {
		Instant now = Instant.now();
		try (PreparedStatement statement = connection.prepareStatement("DELETE FROM VOUCHER WHERE EXPIRES < ?")) {
			statement.setTimestamp(1, Timestamp.from(now));
			cleanUp.set(new CleanUp(now, statement.executeUpdate()));
		}
		return poll;
	}
}
// END SNIPPET: tutorial
