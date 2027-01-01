package net.officefloor.tutorial.supplierhttpserver;

import java.math.BigDecimal;

/**
 * Formats currencies for the {@link CurrencyLibrary}.
 * 
 * @author Daniel Sagenschneider
 */
public interface CurrencyFormat {

	String format(BigDecimal from, BigDecimal to, String currency);
}
