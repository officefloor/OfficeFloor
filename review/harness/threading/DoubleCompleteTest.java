package scratch;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class DoubleCompleteTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	@Test
	public void doubleComplete() throws Exception {
		AtomicInteger profiled = new AtomicInteger();
		this.construct.getOfficeBuilder().setProfiler((p) -> {
			System.out.println("process complete profiled on " + Thread.currentThread().getName() + " handled=" + handled[0]);
			profiled.incrementAndGet();
		});
		TestObject object = new TestObject("MO", this.construct);
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.PROCESS);
		this.construct.triggerFunction("task", null, null);
		Thread.sleep(500);
		try { this.construct.validateNoTopLevelEscalation(); } catch (Throwable t) { System.out.println("top-level escalation (expected): " + t); }
		System.out.println("RESULT processCompleteCount=" + profiled.get());
	}
	static boolean[] handled = new boolean[1];

	public class TestWork {
		public void task(TestObject object) throws Exception { throw new Exception("TEST FAILURE"); }
	}
}
