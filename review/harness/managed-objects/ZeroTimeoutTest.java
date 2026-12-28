package rev;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
@ExtendWith(TestSupportExtension.class)
public class ZeroTimeoutTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();
	private final ThreadedTestSupport threading = new ThreadedTestSupport();
	private final OfficeManagerTestSupport officeManager = new OfficeManagerTestSupport();
	@Test
	public void defaultTimeout() throws Exception {
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true; // no timeout configured (default 0)
		Work work = new Work();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.THREAD);
		ThreadSafeClosure<Throwable> failure = new ThreadSafeClosure<>();
		boolean[] done = new boolean[1];
		this.construct.triggerFunction("task", null, (escalation) -> { failure.set(escalation); done[0] = true; });
		this.threading.waitForTrue(() -> object.managedObjectUser != null);
		this.construct.adjustCurrentTimeMillis(5);
		this.officeManager.runAssetChecks();
		Thread.sleep(500);
		System.out.println("RESULT after 5ms + one asset check: done=" + done[0] + " taskRun=" + work.run + " failure=" + (done[0] ? failure.waitAndGet() : null));
	}
	public class Work { volatile boolean run; public void task(TestObject o) { run = true; } }
}
