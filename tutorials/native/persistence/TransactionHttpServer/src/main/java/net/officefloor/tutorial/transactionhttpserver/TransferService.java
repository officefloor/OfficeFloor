package net.officefloor.tutorial.transactionhttpserver;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import net.officefloor.web.ObjectResponse;

/**
 * Functions to transfer money between accounts.
 * 
 * @author Daniel Sagenschneider
 */
public class TransferService {

	// START SNIPPET: checkPin
	public void checkPin(Transfer transfer, Connection connection)
			throws SQLException, IncorrectPinException, AccountNotFoundException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT PIN FROM ACCOUNT WHERE ID = ?")) {
			statement.setString(1, transfer.getFrom());
			ResultSet account = statement.executeQuery();
			if (!account.next()) {
				throw new AccountNotFoundException();
			}
			if (!account.getString("PIN").equals(transfer.getPin())) {
				update(connection, "UPDATE ACCOUNT SET FAILED_PINS = FAILED_PINS + ? WHERE ID = ?", 1, transfer.getFrom());
				throw new IncorrectPinException();
			}
		}
	}
	// END SNIPPET: checkPin

	// START SNIPPET: withdraw
	public void withdraw(Transfer transfer, Connection connection) throws SQLException, DeclinedException {
		int withdrawn = update(connection, "UPDATE ACCOUNT SET BALANCE = BALANCE - ? WHERE ID = ? AND BALANCE >= ?",
				transfer.getAmount(), transfer.getFrom(), transfer.getAmount());
		if (withdrawn == 0) {
			update(connection, "UPDATE ACCOUNT SET DECLINED = DECLINED + ? WHERE ID = ?", 1, transfer.getFrom());
			throw new DeclinedException();
		}
	}
	// END SNIPPET: withdraw

	// START SNIPPET: deposit
	public void deposit(Transfer transfer, Connection connection)
			throws SQLException, AccountClosedException, AccountNotFoundException {
		try (PreparedStatement statement = connection.prepareStatement("SELECT CLOSED FROM ACCOUNT WHERE ID = ?")) {
			statement.setString(1, transfer.getTo());
			ResultSet account = statement.executeQuery();
			if (!account.next()) {
				throw new AccountNotFoundException();
			}
			if (account.getBoolean("CLOSED")) {
				throw new AccountClosedException();
			}
		}
		update(connection, "UPDATE ACCOUNT SET BALANCE = BALANCE + ? WHERE ID = ?", transfer.getAmount(),
				transfer.getTo());
	}
	// END SNIPPET: deposit

	public void transferred(ObjectResponse<String> response) {
		response.send("Transferred");
	}

	private static int update(Connection connection, String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			for (int i = 0; i < parameters.length; i++) {
				statement.setObject(i + 1, parameters[i]);
			}
			return statement.executeUpdate();
		}
	}
}
