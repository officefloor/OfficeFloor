package rev;
import java.lang.reflect.Proxy;
import java.util.concurrent.*;
import net.officefloor.frame.api.managedobject.source.*;
import net.officefloor.frame.impl.execute.service.SafeManagedObjectService;
public class SafeSvc {
	@SuppressWarnings({"unchecked","rawtypes"})
	public static void main(String[] a) throws Exception {
		ManagedObjectService[] svc = new ManagedObjectService[1];
		ManagedObjectExecuteContext ctx = (ManagedObjectExecuteContext) Proxy.newProxyInstance(SafeSvc.class.getClassLoader(), new Class[]{ManagedObjectExecuteContext.class}, (p, m, args) -> { if (m.getName().equals("addService")) svc[0] = (ManagedObjectService) args[0]; return null; });
		SafeManagedObjectService safe = new SafeManagedObjectService(ctx);
		ManagedObjectServiceContext sc = (ManagedObjectServiceContext) Proxy.newProxyInstance(SafeSvc.class.getClassLoader(), new Class[]{ManagedObjectServiceContext.class}, (p, m, args) -> null);
		svc[0].startServicing(sc);
		CountDownLatch in1 = new CountDownLatch(1), release = new CountDownLatch(1), in2 = new CountDownLatch(1);
		new Thread(() -> { try { safe.service(c -> { in1.countDown(); release.await(); }); } catch (Exception e) {} }).start();
		in1.await();
		new Thread(() -> { try { safe.service(c -> in2.countDown()); } catch (Exception e) {} }).start();
		System.out.println("RESULT second entered while first in-flight (2s wait): " + in2.await(2, TimeUnit.SECONDS));
		release.countDown();
		System.out.println("RESULT second entered after first released: " + in2.await(2, TimeUnit.SECONDS));
	}
}
