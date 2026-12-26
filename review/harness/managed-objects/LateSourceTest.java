package rev;
import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
@ExtendWith(TestSupportExtension.class)
public class LateSourceTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();
	private final ThreadedTestSupport threading = new ThreadedTestSupport();
	@Test public void functionScope() throws Exception { run(ManagedObjectScope.FUNCTION); }
	@Test public void threadScope() throws Exception { run(ManagedObjectScope.THREAD); }
	@Test public void processScope() throws Exception { run(ManagedObjectScope.PROCESS); }
	void run(ManagedObjectScope scope) throws Exception {
		TestObject object = new TestObject("MO", this.construct);
		object.isDelaySource = true;
		object.isRecycleFunction = true;
		object.managedObjectBuilder.setTimeout(1_000_000);
		Work work = new Work();
		ReflectiveFunctionBuilder a = this.construct.constructFunction(work, "a");
		a.buildFlow("b", null, false);
		a.buildAsynchronousFlow();
		this.construct.constructFunction(work, "b").buildObject("MO", scope);
		ThreadSafeClosure<Throwable> failure = new ThreadSafeClosure<>();
		boolean[] done = new boolean[1];
		this.construct.triggerFunction("a", null, (escalation) -> { failure.set(escalation); done[0] = true; });
		boolean waiting = true;
		try { this.threading.waitForTrue(() -> object.managedObjectUser != null); } catch (Throwable t) { waiting = false; }
		System.out.println("RESULT " + scope + " b waiting on source=" + waiting + " asyncFlow=" + (work.flow != null));
		work.flow.complete(() -> { throw new Exception("ASYNC FAIL"); });
		this.threading.waitForTrue(() -> done[0]);
		System.out.println("RESULT " + scope + " process completed with " + failure.waitAndGet() + " bRun=" + work.bRun);
		object.managedObjectUser.setManagedObject(object); // late arrival
		Thread.sleep(500);
		System.out.println("RESULT " + scope + " late MO recycled=" + (object.recycledManagedObject != null) + " bRun=" + work.bRun);
	}
	public class Work {
		volatile AsynchronousFlow flow; volatile boolean bRun;
		public void a(ReflectiveFlow f, AsynchronousFlow flow) { this.flow = flow; f.doFlow(null, (e) -> {}); }
		public void b(TestObject o) { bRun = true; }
	}
}
