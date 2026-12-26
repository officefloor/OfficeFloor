/*-
 * #%L
 * OfficeFrame
 * %%
 * Copyright (C) 2005 - 2020 Daniel Sagenschneider
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

package net.officefloor.frame.impl.execute.function;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.officefloor.frame.impl.execute.linkedlistset.AbstractLinkedListSetEntry;
import net.officefloor.frame.impl.execute.linkedlistset.StrictLinkedListSet;
import net.officefloor.frame.internal.structure.Flow;
import net.officefloor.frame.internal.structure.FunctionState;
import net.officefloor.frame.internal.structure.FunctionStateContext;
import net.officefloor.frame.internal.structure.LinkedListSet;
import net.officefloor.frame.internal.structure.ThreadState;
import net.officefloor.frame.test.OfficeFrameTestCase;

/**
 * Tests the {@link LinkedListSetPromise}.
 *
 * @author Daniel Sagenschneider
 */
public class LinkedListSetPromiseTest extends OfficeFrameTestCase {

	/**
	 * Names of the {@link FunctionState} instances run (in order run).
	 */
	private final List<String> run = new ArrayList<>();

	/**
	 * {@link ThreadState} indicated by the {@link FunctionState} being executed.
	 */
	private ThreadState executingThreadState = null;

	/**
	 * {@link ThreadState} indicated on running each {@link FunctionState}.
	 */
	private final List<ThreadState> runThreadStates = new ArrayList<>();

	/**
	 * Ensure nothing to undertake if no entries.
	 */
	public void testNoEntries() throws Throwable {
		this.doTest(new String[0]);
	}

	/**
	 * Ensure undertakes all entries.
	 */
	public void testAllEntries() throws Throwable {
		this.doTest(new String[] { "A", "B", "C" }, "A", "A-then", "B", "B-then", "C", "C-then");
	}

	/**
	 * Ensure undertakes remaining entries when first entry has nothing to
	 * undertake.
	 */
	public void testFirstEntryWithNothingToUndertake() throws Throwable {
		this.doTest(new String[] { null, "B" }, "B", "B-then");
	}

	/**
	 * Ensure completes the previous entry when last entry has nothing to undertake.
	 */
	public void testLastEntryWithNothingToUndertake() throws Throwable {
		this.doTest(new String[] { "A", null }, "A", "A-then");
	}

	/**
	 * Ensure undertakes all other entries when a middle entry has nothing to
	 * undertake.
	 */
	public void testMiddleEntryWithNothingToUndertake() throws Throwable {
		this.doTest(new String[] { "A", null, "C" }, "A", "A-then", "C", "C-then");
	}

	/**
	 * Ensure nothing to undertake if all entries have nothing to undertake.
	 */
	public void testAllEntriesWithNothingToUndertake() throws Throwable {
		this.doTest(new String[] { null, null });
	}

	/**
	 * Ensure each entry is undertaken indicating its own {@link ThreadState} (so
	 * is run with the locks and by the team it requires).
	 */
	public void testEachEntryUndertakenWithItsThreadState() throws Throwable {

		// Entries for different thread states
		ThreadState one = this.createMock(ThreadState.class);
		ThreadState two = this.createMock(ThreadState.class);
		StrictLinkedListSet<MockEntry, Object> set = this.createSet();
		set.addEntry(new MockEntry("A", one));
		set.addEntry(new MockEntry("B", two));

		// Undertake the entries
		this.execute(LinkedListSetPromise.all(set, (entry) -> entry.createFunction()));

		// Ensure each run indicating its thread state
		assertEquals("Incorrect functions run", Arrays.asList("A", "A-then", "B", "B-then"), this.run);
		assertSame("Incorrect thread state for A", one, this.runThreadStates.get(0));
		assertSame("Incorrect thread state for A-then", one, this.runThreadStates.get(1));
		assertSame("Incorrect thread state for B", two, this.runThreadStates.get(2));
		assertSame("Incorrect thread state for B-then", two, this.runThreadStates.get(3));
	}

	/**
	 * Undertakes the test, for both all and purge.
	 * 
	 * @param entryNames  Names of the entries. <code>null</code> name for entry
	 *                    with nothing to undertake.
	 * @param expectedRun Names of the {@link FunctionState} instances expected to
	 *                    be run.
	 */
	private void doTest(String[] entryNames, String... expectedRun) throws Throwable {

		// Undertake for all
		StrictLinkedListSet<MockEntry, Object> set = this.createSet(entryNames);
		this.execute(LinkedListSetPromise.all(set, (entry) -> entry.createFunction()));
		assertEquals("Incorrect functions run for all", Arrays.asList(expectedRun), this.run);

		// Undertake for purge
		this.run.clear();
		this.execute(LinkedListSetPromise.purge(set, (entry) -> entry.createFunction()));
		assertEquals("Incorrect functions run for purge", Arrays.asList(expectedRun), this.run);
		assertNull("Should purge the entries", set.getHead());
	}

	/**
	 * Executes the {@link FunctionState} (as would the function loop).
	 * 
	 * @param function {@link FunctionState}. May be <code>null</code>.
	 */
	private void execute(FunctionState function) throws Throwable {
		FunctionStateContext context = new FunctionStateContext() {
			@Override
			public FunctionState executeDelegate(FunctionState delegate) throws Throwable {
				return delegate.execute(this);
			}
		};
		while (function != null) {
			this.executingThreadState = function.getThreadState();
			function = function.execute(context);
		}
	}

	/**
	 * Creates the {@link LinkedListSet}.
	 * 
	 * @param entryNames Names of the entries.
	 * @return {@link LinkedListSet}.
	 */
	private StrictLinkedListSet<MockEntry, Object> createSet(String... entryNames) {
		final Object owner = this;
		StrictLinkedListSet<MockEntry, Object> set = new StrictLinkedListSet<MockEntry, Object>() {
			@Override
			protected Object getOwner() {
				return owner;
			}
		};
		for (String entryName : entryNames) {
			set.addEntry(new MockEntry(entryName, null));
		}
		return set;
	}

	/**
	 * Mock entry.
	 */
	private class MockEntry extends AbstractLinkedListSetEntry<MockEntry, Object> {

		private final String name;

		private final ThreadState threadState;

		private MockEntry(String name, ThreadState threadState) {
			this.name = name;
			this.threadState = threadState;
		}

		private FunctionState createFunction() {
			return (this.name == null) ? null
					: new MockFunction(this.name, this.threadState,
							new MockFunction(this.name + "-then", this.threadState, null));
		}

		@Override
		public Object getLinkedListSetOwner() {
			return LinkedListSetPromiseTest.this;
		}
	}

	/**
	 * Mock {@link FunctionState}.
	 */
	private class MockFunction extends AbstractLinkedListSetEntry<FunctionState, Flow> implements FunctionState {

		private final String name;

		private final ThreadState threadState;

		private final FunctionState next;

		private MockFunction(String name, ThreadState threadState, FunctionState next) {
			this.name = name;
			this.threadState = threadState;
			this.next = next;
		}

		@Override
		public ThreadState getThreadState() {
			return this.threadState;
		}

		@Override
		public FunctionState execute(FunctionStateContext context) throws Throwable {
			LinkedListSetPromiseTest.this.run.add(this.name);
			LinkedListSetPromiseTest.this.runThreadStates.add(LinkedListSetPromiseTest.this.executingThreadState);
			return this.next;
		}
	}

}
