package net.officefloor.tutorial.supplierhttpserver;

import net.officefloor.compile.spi.supplier.source.SupplierSourceContext;
import net.officefloor.compile.spi.supplier.source.impl.AbstractSupplierSource;

/**
 * Supplies the objects of the {@link CurrencyLibrary}.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CurrencySupplierSource extends AbstractSupplierSource {

	private CurrencyLibrary library;

	@Override
	protected void loadSpecification(SpecificationContext context) {
		context.addProperty("base");
	}

	@Override
	public void supply(SupplierSourceContext context) throws Exception {
		this.library = new CurrencyLibrary(context.getProperty("base"));
		context.addManagedObjectSource(null, ExchangeRates.class,
				new SuppliedObject<>(ExchangeRates.class, this.library.getExchangeRates()));
		context.addManagedObjectSource(null, CurrencyFormat.class,
				new SuppliedObject<>(CurrencyFormat.class, this.library.getCurrencyFormat()));
	}

	@Override
	public void terminate() {
		this.library.close();
	}
}
// END SNIPPET: tutorial
