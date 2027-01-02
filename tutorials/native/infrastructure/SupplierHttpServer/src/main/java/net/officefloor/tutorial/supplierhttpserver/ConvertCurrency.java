package net.officefloor.tutorial.supplierhttpserver;

import java.math.BigDecimal;

import net.officefloor.web.HttpPathParameter;
import net.officefloor.web.ObjectResponse;

/**
 * Converts an amount to another currency.
 * 
 * @author Daniel Sagenschneider
 */
// START SNIPPET: tutorial
public class ConvertCurrency {

	public void convert(@HttpPathParameter("currency") String currency, @HttpPathParameter("amount") String amount,
			ExchangeRates rates, CurrencyFormat format, ObjectResponse<String> response) {
		BigDecimal from = new BigDecimal(amount);
		response.send(format.format(from, from.multiply(rates.getRate(currency)), currency));
	}
}
// END SNIPPET: tutorial
