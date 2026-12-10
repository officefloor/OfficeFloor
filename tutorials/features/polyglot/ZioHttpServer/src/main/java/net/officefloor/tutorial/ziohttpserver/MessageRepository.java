package net.officefloor.tutorial.ziohttpserver;

import java.util.Optional;

// START SNIPPET: tutorial
public interface MessageRepository {

	Optional<Message> findById(Integer id);
}
// END SNIPPET: tutorial