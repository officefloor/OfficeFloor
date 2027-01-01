package net.officefloor.tutorial.supplierhttpserver;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stands in for the library of someone else. It creates its own objects, and must be closed.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class CurrencyLibrary implements AutoCloseable {

	public static final AtomicInteger OPEN = new AtomicInteger();

	private final String base;

	public CurrencyLibrary(String base) {
		this.base = base;
		OPEN.incrementAndGet();
	}

	public ExchangeRates getExchangeRates() {
		Map<String, BigDecimal> rates = Map.of("USD", new BigDecimal("0.50"), "NZD", new BigDecimal("1.10"));
		return rates::get;
	}

	public CurrencyFormat getCurrencyFormat() {
		return (from, to, currency) -> from + " " + this.base + " is " + to + " " + currency;
	}

	@Override
	public void close() {
		OPEN.decrementAndGet();
	}
}
// END SNIPPET: tutorial
