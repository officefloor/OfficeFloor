package scratch;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFlow;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class SpawnThenThrowTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	@Test
	public void spawnThenThrow() throws Exception {
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder trigger = this.construct.constructFunction(work, "trigger");
		trigger.buildFlow("spawn", null, true);
		this.construct.constructFunction(work, "spawn");
		Thread t = new Thread(() -> {
			try {
				this.construct.invokeFunction("trigger", null);
				System.out.println("RESULT: completed without exception");
			} catch (Throwable ex) {
				System.out.println("RESULT: threw " + ex);
			}
		});
		t.setDaemon(true);
		t.start();
		t.join(15000);
		if (t.isAlive()) {
			System.out.println("RESULT: HUNG");
			StackTraceElement[] st = t.getStackTrace();
			for (int i = 0; i < Math.min(st.length, 25); i++) System.out.println("   at " + st[i]);
		}
		System.out.println("spawned=" + work.spawned);
	}

	public class TestWork {
		volatile boolean spawned = false;
		public void trigger(ReflectiveFlow flow) throws Exception {
			flow.doFlow(null, null);
			throw new Exception("TEST FAILURE");
		}
		public void spawn() {
			this.spawned = true;
		}
	}
}
