package scratch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.test.BackPressureTeamSource;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class DefaultTeamOverloadTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	@Test
	public void overloadedDefaultTeam() throws Exception {
		this.construct.constructTeam("DEFAULT", BackPressureTeamSource.class);
		this.construct.getOfficeBuilder().setDefaultTeam("DEFAULT");
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder trigger = this.construct.constructFunction(work, "trigger");
		trigger.buildAsynchronousFlow();
		Throwable[] esc = new Throwable[1];
		boolean[] complete = new boolean[1];
		this.construct.triggerFunction("trigger", null, (e) -> { esc[0] = e; complete[0] = true; });
		System.out.println("after trigger: complete=" + complete[0]);
		Thread t = new Thread(() -> {
			try {
				work.flow.complete(null);
				System.out.println("RESULT complete() returned normally");
			} catch (Throwable ex) {
				System.out.println("RESULT complete() threw " + ex.getClass().getName());
			}
		});
		t.start(); t.join(3000); for (int k=0;k<2;k++){ StackTraceElement[] st = t.getStackTrace(); System.out.println("STACK depth=" + st.length + " state=" + t.getState()); for (int i = 0; i < Math.min(st.length, 14); i++) System.out.println("   at " + st[i]); Thread.sleep(500);} 
		System.out.println("RESULT hung=" + t.isAlive() + " processComplete=" + complete[0] + " escalation=" + esc[0]);
	}

	public class TestWork {
		volatile AsynchronousFlow flow;
		public void trigger(AsynchronousFlow flow) { this.flow = flow; }
	}
}
