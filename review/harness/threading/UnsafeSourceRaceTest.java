package scratch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.internal.structure.MonitorClock;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class UnsafeSourceRaceTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	@Test
	public void race() throws Exception {
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;
		object.managedObjectBuilder.setTimeout(1000);
		boolean[] done = new boolean[1];
		boolean interleave = Boolean.getBoolean("interleave");
		Thread main = Thread.currentThread();
		this.construct.getOfficeBuilder().setMonitorClock(new MonitorClock() {
			public long currentTimeMillis() {
				if (interleave && Thread.currentThread() == main && object.managedObjectUser != null && !done[0]) {
					done[0] = true;
					// Simulate the source's thread supplying the managed object right now
					Thread t2 = new Thread(() -> object.managedObjectUser.setManagedObject(object));
					t2.start();
					try { t2.join(5000); } catch (InterruptedException e) {}
					System.out.println("T2 finished (not blocked by lock): " + !t2.isAlive());
				}
				return 1000000L;
			}
		});
		TestWork work = new TestWork();
		this.construct.constructFunction(work, "task").buildObject("MO", ManagedObjectScope.THREAD);
		Throwable[] esc = new Throwable[1];
		boolean[] complete = new boolean[1];
		this.construct.triggerFunction("task", null, (e) -> { esc[0] = e; complete[0] = true; });
		if (!interleave) {
			Thread t2 = new Thread(() -> object.managedObjectUser.setManagedObject(object));
			t2.start(); t2.join();
		}
		Thread.sleep(500);
		System.out.println("RESULT interleave=" + interleave + " taskRun=" + work.run + " processComplete=" + complete[0] + " escalation=" + esc[0]);
	}

	public class TestWork {
		volatile boolean run = false;
		public void task(TestObject object) { this.run = true; }
	}
}
