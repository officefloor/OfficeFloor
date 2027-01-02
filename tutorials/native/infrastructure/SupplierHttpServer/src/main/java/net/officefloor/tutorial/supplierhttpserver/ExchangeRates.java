package net.officefloor.tutorial.supplierhttpserver;

import java.math.BigDecimal;

/**
 * Exchange rates of the {@link CurrencyLibrary}.
 * 
 * @author Daniel Sagenschneider
 */
public interface ExchangeRates {

	BigDecimal getRate(String currency);
}
