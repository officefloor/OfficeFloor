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

package net.officefloor.frame.impl.execute.governance;

import net.officefloor.frame.api.governance.Governance;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.pool.ManagedObjectPool;
import net.officefloor.frame.api.managedobject.source.ManagedObjectSource;
import net.officefloor.frame.api.managedobject.source.ManagedObjectUser;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.frame.test.AbstractOfficeConstructTestCase;
import net.officefloor.frame.test.ReflectiveFunctionBuilder;
import net.officefloor.frame.test.TestObject;

/**
 * Ensures the extension for {@link Governance} is extracted from the
 * {@link ManagedObject} sourced from the {@link ManagedObjectSource}, rather
 * than the {@link ManagedObject} wrapping it from the {@link ManagedObjectPool}.
 * 
 * @author Daniel Sagenschneider
 */
public class GovernPooledManagedObjectTest extends AbstractOfficeConstructTestCase {

	/**
	 * {@link ManagedObject} the extension was extracted from.
	 */
	private ManagedObject extensionSource = null;

	/**
	 * Ensure extension is extracted from the sourced {@link ManagedObject}.
	 */
	public void testGovernSourcedManagedObjectOfPool() throws Exception {

		// Construct the managed object with pool wrapping the managed object
		TestObject object = new TestObject("MO", this, true);
		object.managedObjectBuilder
				.setManagedObjectPool((context) -> new WrappingPool(context.getManagedObjectSource()));
		object.enhanceMetaData = (context) -> context.addManagedObjectExtension(Object.class, (managedObject) -> {
			this.extensionSource = managedObject;
			return managedObject;
		});

		// Construct the function with governance over the managed object
		TestWork work = new TestWork();
		ReflectiveFunctionBuilder task = this.constructFunction(work, "task");
		task.buildObject("MO", ManagedObjectScope.THREAD).mapGovernance("GOVERNANCE");
		task.getBuilder().addGovernance("GOVERNANCE");
		this.constructGovernance(work, "GOVERNANCE").enforce("enforce");

		// Invoke the function
		this.invokeFunction("task", null);

		// Ensure governance provided the extension of the sourced managed object
		assertSame("Extension should be from sourced managed object", object, this.extensionSource);
		assertNotNull("Governance should be enforced", work.enforcedExtensions);
		assertEquals("Incorrect number of extensions", 1, work.enforcedExtensions.length);
		assertSame("Incorrect extension", object, work.enforcedExtensions[0]);
	}

	/**
	 * Test functionality.
	 */
	public class TestWork {

		private Object[] enforcedExtensions = null;

		public void task(TestObject object) {
		}

		public void enforce(Object[] extensions) {
			this.enforcedExtensions = extensions;
		}
	}

	/**
	 * {@link ManagedObjectPool} that wraps the sourced {@link ManagedObject}.
	 */
	private static class WrappingPool implements ManagedObjectPool {

		private final ManagedObjectSource<?, ?> managedObjectSource;

		private WrappingPool(ManagedObjectSource<?, ?> managedObjectSource) {
			this.managedObjectSource = managedObjectSource;
		}

		@Override
		public ManagedObject getSourcedManagedObject(ManagedObject pooledManagedObject) {
			return ((WrappedManagedObject) pooledManagedObject).delegate;
		}

		@Override
		public void sourceManagedObject(ManagedObjectUser user) {
			this.managedObjectSource.sourceManagedObject(new ManagedObjectUser() {

				@Override
				public void setManagedObject(ManagedObject managedObject) {
					user.setManagedObject(new WrappedManagedObject(managedObject));
				}

				@Override
				public void setFailure(Throwable cause) {
					user.setFailure(cause);
				}
			});
		}

		@Override
		public void returnManagedObject(ManagedObject managedObject) {
		}

		@Override
		public void lostManagedObject(ManagedObject managedObject, Throwable cause) {
		}

		@Override
		public void empty() {
		}
	}

	/**
	 * Wrapped {@link ManagedObject}.
	 */
	private static class WrappedManagedObject implements ManagedObject {

		private final ManagedObject delegate;

		private WrappedManagedObject(ManagedObject delegate) {
			this.delegate = delegate;
		}

		@Override
		public Object getObject() throws Throwable {
			return this.delegate.getObject();
		}
	}

}
