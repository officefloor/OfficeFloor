package net.officefloor.tutorial.rolehttpserver;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Set;

import net.officefloor.web.security.store.CredentialEntry;
import net.officefloor.web.security.store.CredentialStore;

/**
 * Users of the application.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class UserStore implements CredentialStore {

	private static final String ALGORITHM = "SHA-256";

	private record User(byte[] password, Set<String> roles) implements CredentialEntry {

		@Override
		public byte[] retrieveCredentials() {
			return this.password;
		}

		@Override
		public Set<String> retrieveRoles() {
			return this.roles;
		}
	}

	// Production code would retrieve the users from a database
	private static final Map<String, User> USERS = Map.of(
			"ann", new User(hash("ann-password"), Set.of("manager")),
			"sam", new User(hash("sam-password"), Set.of("staff")),
			"cat", new User(hash("cat-password"), Set.of()));

	@Override
	public String getAlgorithm() {
		return ALGORITHM;
	}

	@Override
	public CredentialEntry retrieveCredentialEntry(String userId, String realm) {
		return USERS.get(userId); // null if no such user
	}

	private static byte[] hash(String password) {
		try {
			return MessageDigest.getInstance(ALGORITHM).digest(password.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}
}
// END SNIPPET: tutorial
