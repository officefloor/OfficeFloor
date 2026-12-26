package rev;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
public class SpawnGovTest extends AbstractOfficeConstructTestCase {
	public void testProcessMoGovernedInSpawnedThread() throws Throwable {
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (md) -> md.addManagedObjectExtension(TestObject.class, (mo) -> (TestObject) mo);
		Work work = new Work();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.PROCESS).mapGovernance("GOVERNANCE");
		task.buildFlow("spawned", null, true);
		ReflectiveFunctionBuilder spawned = this.constructFunction(work, "spawned");
		spawned.buildObject("MO");
		spawned.getBuilder().addGovernance("GOVERNANCE");
		Gov g = new Gov();
		this.constructGovernance(g, "GOVERNANCE").enforce("enforce");
		this.invokeFunction("task", null);
		assertTrue("spawned run", work.spawned);
		System.out.println("RESULT enforce extensions=" + (g.ext == null ? "not-enforced" : "" + g.ext.length));
		assertNotNull("enforced", g.ext);
		assertEquals("process MO should be governed by spawned thread's governance", 1, g.ext.length);
	}
	public class Work {
		volatile boolean spawned = false;
		public void task(TestObject o, ReflectiveFlow flow) { flow.doFlow(null, (e) -> {}); }
		public void spawned(TestObject o) { spawned = true; }
	}
	public class Gov { volatile Object[] ext; public void enforce(Object[] ext) { this.ext = ext; } }
}
