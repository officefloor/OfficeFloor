package net.officefloor.tutorial.supplierhttpserver;

import net.officefloor.frame.api.build.None;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.api.managedobject.source.impl.AbstractManagedObjectSource;

/**
 * Provides an existing object for dependency injection.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class SuppliedObject<T> extends AbstractManagedObjectSource<None, None> {

	private final Class<T> type;

	private final T object;

	public SuppliedObject(Class<T> type, T object) {
		this.type = type;
		this.object = object;
	}

	@Override
	protected void loadSpecification(SpecificationContext context) {
		// No configuration required
	}

	@Override
	protected void loadMetaData(MetaDataContext<None, None> context) throws Exception {
		context.setObjectClass(this.type);
	}

	@Override
	protected ManagedObject getManagedObject() {
		return () -> this.object;
	}
}
// END SNIPPET: tutorial
