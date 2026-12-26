package rev;
import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.test.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
@ExtendWith(TestSupportExtension.class)
public class AsyncFailTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();
	private final ThreadedTestSupport threading = new ThreadedTestSupport();
	@Test public void withFlow() throws Exception { run(true); }
	@Test public void withoutFlow() throws Exception { run(false); }
	void run(boolean isFlow) throws Exception {
		Work work = new Work(); work.isFlow = isFlow;
		ReflectiveFunctionBuilder a = this.construct.constructFunction(work, "a");
		a.buildFlow("b", null, false);
		a.buildAsynchronousFlow();
		this.construct.constructFunction(work, "b");
		ThreadSafeClosure<Throwable> failure = new ThreadSafeClosure<>();
		boolean[] done = new boolean[1];
		this.construct.triggerFunction("a", null, (escalation) -> { failure.set(escalation); done[0] = true; });
		work.flow.complete(() -> { throw new Exception("ASYNC FAIL"); });
		this.threading.waitForTrue(() -> done[0]);
		System.out.println("RESULT doFlowPending=" + isFlow + " process escalation=" + failure.waitAndGet() + " bRun=" + work.bRun + " flowCallback=" + work.cb);
	}
	public class Work {
		volatile AsynchronousFlow flow; volatile boolean bRun, isFlow; volatile String cb = "not-called";
		public void a(ReflectiveFlow f, AsynchronousFlow flow) { this.flow = flow; if (isFlow) f.doFlow(null, (e) -> { cb = "called:" + e; }); }
		public void b() { bRun = true; }
	}
}
