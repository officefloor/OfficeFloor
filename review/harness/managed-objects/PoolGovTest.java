package rev;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.pool.ManagedObjectPool;
import net.officefloor.frame.api.managedobject.source.ManagedObjectSource;
import net.officefloor.frame.api.managedobject.source.ManagedObjectUser;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.*;
public class PoolGovTest extends AbstractOfficeConstructTestCase {
	Object extensionSource = null;
	public void testGovernAdaptedPooled() throws Throwable {
		TestObject object = new TestObject("MO", this, true);
		object.managedObjectBuilder.setManagedObjectPool((context) -> new Pool(context.getManagedObjectSource()));
		object.enhanceMetaData = (md) -> md.addManagedObjectExtension(Object.class, (mo) -> { extensionSource = mo; return mo; });
		ReflectiveFunctionBuilder task = this.constructFunction(new Work(), "task");
		task.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");
		Gov g = new Gov();
		this.constructGovernance(g, "GOVERNANCE").enforce("enforce");
		this.invokeFunction("task", null);
		System.out.println("RESULT extensionSource=" + extensionSource.getClass().getName() + " isSourced=" + (extensionSource == object));
		assertSame("should be sourced MO", object, extensionSource);
	}
	public class Work { public void task(TestObject o) {} }
	public class Gov { public void enforce(Object[] ext) {} }
	private class Pool implements ManagedObjectPool {
		final ManagedObjectSource<?, ?> mos;
		Pool(ManagedObjectSource<?, ?> mos) { this.mos = mos; }
		public ManagedObject getSourcedManagedObject(ManagedObject p) { return ((Adapted) p).delegate; }
		public void sourceManagedObject(ManagedObjectUser user) {
			this.mos.sourceManagedObject(new ManagedObjectUser() {
				public void setManagedObject(ManagedObject mo) { user.setManagedObject(new Adapted(mo)); }
				public void setFailure(Throwable cause) { user.setFailure(cause); }
			});
		}
		public void returnManagedObject(ManagedObject mo) {}
		public void lostManagedObject(ManagedObject mo, Throwable cause) {}
		public void empty() {}
	}
	private static class Adapted implements ManagedObject {
		final ManagedObject delegate;
		Adapted(ManagedObject d) { this.delegate = d; }
		public Object getObject() throws Throwable { return this.delegate.getObject(); }
	}
}
