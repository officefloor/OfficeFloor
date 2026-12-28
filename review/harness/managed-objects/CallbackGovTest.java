package rev;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
public class CallbackGovTest extends AbstractOfficeConstructTestCase {
	public void testSameThread() throws Throwable { this.doTest(false); }
	public void testSpawnedThread() throws Throwable { this.doTest(true); }
	void doTest(boolean isSpawn) throws Throwable {
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (md) -> md.addManagedObjectExtension(TestObject.class, (mo) -> (TestObject) mo);
		Work work = new Work();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildFlow("governed", null, isSpawn);
		task.setNextFunction("next");
		ReflectiveFunctionBuilder governed = this.constructFunction(work, "governed");
		governed.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		governed.getBuilder().addGovernance("GOVERNANCE");
		this.constructFunction(work, "next");
		Gov g = new Gov();
		ReflectiveGovernanceBuilder gb = this.constructGovernance(g, "GOVERNANCE");
		gb.enforce("enforce");
		gb.disregard("disregard");
		this.invokeFunction("task", null);
		System.out.println("RESULT spawn=" + isSpawn + " callbackEscalation=" + work.handled + " next=" + work.next + " enforced(commit)=" + g.enforced + " disregarded(rollback)=" + g.disregarded);
	}
	public class Work {
		volatile Throwable handled; volatile boolean next;
		public void task(ReflectiveFlow flow) { flow.doFlow(null, (e) -> { handled = e; }); }
		public void governed(TestObject o) throws Exception { throw new Exception("TEST FAILURE IN TRANSACTION"); }
		public void next() { next = true; }
	}
	public class Gov { volatile boolean enforced, disregarded;
		public void enforce(Object[] ext) { enforced = true; }
		public void disregard(Object[] ext) { disregarded = true; } }
}
