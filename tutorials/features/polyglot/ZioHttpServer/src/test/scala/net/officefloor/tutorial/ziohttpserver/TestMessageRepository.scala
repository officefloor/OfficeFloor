package net.officefloor.tutorial.ziohttpserver

import java.util.Optional

/**
 * Test {@link TestMessageRepository}.
 */
class TestMessageRepository(id: Int, content: String) extends MessageRepository {

  override def findById(id: Integer): Optional[Message] =
    Optional.of(new Message(id, content))

}
