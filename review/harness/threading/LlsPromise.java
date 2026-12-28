package scratch;

import java.util.*;
import net.officefloor.frame.impl.execute.function.LinkedListSetPromise;
import net.officefloor.frame.impl.execute.linkedlistset.*;
import net.officefloor.frame.internal.structure.*;

public class LlsPromise {
	static class Entry extends AbstractLinkedListSetEntry<Entry, Object> {
		final String name; Entry(String n) { name = n; }
		public Object getLinkedListSetOwner() { return OWNER; }
	}
	static final Object OWNER = new Object();
	static List<String> ran = new ArrayList<>();


	static class Fn extends AbstractLinkedListSetEntry<FunctionState, Flow> implements FunctionState {
		final String name; final FunctionState next;
		Fn(String name, FunctionState next) { this.name = name; this.next = next; }
		public ThreadState getThreadState() { return null; }
		public FunctionState execute(FunctionStateContext context) { ran.add(name); return next; }
	}

	static void run(String label, String... spec) throws Throwable {
		ran.clear();
		StrictLinkedListSet<Entry, Object> set = new StrictLinkedListSet<Entry, Object>() {
			protected Object getOwner() { return OWNER; }
		};
		for (String s : spec) set.addEntry(new Entry(s));
		FunctionState f = LinkedListSetPromise.all(set, (e) -> e.name.startsWith("null") ? null : new Fn(e.name, new Fn(e.name + "-followup", null)));
		FunctionStateContext ctx = new FunctionStateContext() {
			public FunctionState executeDelegate(FunctionState d) throws Throwable { return d.execute(this); }
		};
		while (f != null) f = f.execute(ctx);
		System.out.println(label + " entries=" + Arrays.toString(spec) + " ran=" + ran);
	}

	public static void main(String[] a) throws Throwable {
		run("baseline     ", "A", "B");
		run("leading null ", "null1", "B");
		run("trailing null", "A", "null2");
		run("middle null  ", "A", "null1", "C");
	}
}
