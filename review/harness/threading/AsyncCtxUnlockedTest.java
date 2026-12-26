package scratch;

import java.lang.reflect.Field;
import java.util.concurrent.locks.Lock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import net.officefloor.frame.api.function.AsynchronousFlow;
import net.officefloor.frame.impl.execute.thread.ThreadStateImpl;
import net.officefloor.frame.internal.structure.LinkedListSet;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.ConstructTestSupport;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestObject;
import net.officefloor.frame.test.TestSupportExtension;

@ExtendWith(TestSupportExtension.class)
public class AsyncCtxUnlockedTest {
	private final ConstructTestSupport construct = new ConstructTestSupport();

	static Object get(Object o, Class<?> c, String name) throws Exception {
		Field f = c.getDeclaredField(name); f.setAccessible(true); return f.get(o);
	}

	@Test
	public void unlocked() throws Exception {
		TestObject object = new TestObject("MO", this.construct);
		object.isAsynchronousManagedObject = true;
		object.managedObjectBuilder.setTimeout(100000);
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.construct.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.PROCESS);
		task.buildAsynchronousFlow(); // keeps process alive
		this.construct.triggerFunction("task", null, null);
		ThreadStateImpl ts = work.threadState;
		Lock lock = (Lock) get(ts, ThreadStateImpl.class, "lock");
		LinkedListSet<?, ?> flows = (LinkedListSet<?, ?>) get(ts, ThreadStateImpl.class, "activeFlows");
		// This (test) thread now holds the ThreadState lock, as a team thread executing it would
		lock.lock();
		try {
			Object tailBefore = flows.getTail();
			Thread external = new Thread(() -> object.asynchronousContext.complete(() -> {}));
			external.start();
			external.join(1000);
			Object tailAfter = flows.getTail();
			System.out.println("RESULT lockHeldByOtherThread=true activeFlowsMutatedByExternalThread=" + (tailBefore != tailAfter)
					+ " externalThreadNowBlockedOnLock=" + external.isAlive());
		} finally {
			lock.unlock();
		}
	}

	public class TestWork {
		volatile ThreadStateImpl ts; volatile ThreadStateImpl threadState;
		public void task(TestObject object, AsynchronousFlow flow) throws Exception {
			Field f = ThreadStateImpl.class.getDeclaredField("activeThreadState"); f.setAccessible(true);
			Object active = ((ThreadLocal<?>) f.get(null)).get();
			Field t = active.getClass().getDeclaredField("threadState"); t.setAccessible(true);
			this.threadState = (ThreadStateImpl) t.get(active);
		}
	}
}
