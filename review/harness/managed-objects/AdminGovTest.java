package rev;
import net.officefloor.frame.api.administration.GovernanceManager;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
public class AdminGovTest extends AbstractOfficeConstructTestCase {
	public void testEnforceInactive() throws Throwable {
		this.getOfficeBuilder().setManuallyManageGovernance(true);
		TestObject object = new TestObject("MO", this);
		object.enhanceMetaData = (c) -> c.addManagedObjectExtension(TestObject.class, (mo) -> (TestObject) mo);
		Work work = new Work();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("MO");
		this.bindManagedObject("MO", ManagedObjectScope.THREAD, task.getBuilder()).mapGovernance("GOVERNANCE");
		this.constructGovernance(new Gov(), "GOVERNANCE").enforce("enforce");
		task.postAdminister("post").buildGovernance("GOVERNANCE");
		try { this.invokeFunction("task", null); System.out.println("RESULT no failure"); }
		catch (Throwable ex) { System.out.println("RESULT failure=" + ex + " @ " + ex.getStackTrace()[0]); }
	}
	public class Work {
		public void task(TestObject o) {}
		public void post(TestObject[] e, GovernanceManager g) { g.enforceGovernance(); }
	}
	public class Gov { public void enforce(TestObject[] e) {} }
}
