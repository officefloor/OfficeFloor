package scratch;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class DoubleCallbackTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	@Test
	public void doubleCallback() throws Exception {
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder trigger = this.construct.constructFunction(work, "trigger");
		trigger.buildFlow("spawn", null, true);
		this.construct.constructFunction(work, "spawn");
		AtomicInteger callbacks = new AtomicInteger();
		this.construct.triggerFunction("trigger", null, (e) -> {
			System.out.println("process callback #" + callbacks.incrementAndGet() + " escalation=" + e + " thread=" + Thread.currentThread().getName());
		});
		System.out.println("trigger returned; callbacks so far=" + callbacks.get());
		work.latch.countDown();
		Thread.sleep(1000);
		try { this.construct.validateNoTopLevelEscalation(); } catch (Throwable t) { System.out.println("top-level escalation: " + t); }
		System.out.println("RESULT callbackCount=" + callbacks.get());
	}

	public class TestWork {
		final CountDownLatch latch = new CountDownLatch(1);
		public void trigger(ReflectiveFlow flow) { flow.doFlow(null, null); }
		public void spawn() throws Exception { latch.await(); throw new Exception("SPAWN FAILURE"); }
	}
}
