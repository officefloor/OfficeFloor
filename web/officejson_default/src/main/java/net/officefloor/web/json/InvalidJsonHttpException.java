/*-
 * #%L
 * JSON default for Web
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

package net.officefloor.web.json;

import net.officefloor.server.http.HttpException;
import net.officefloor.server.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.exc.StreamReadException;

/**
 * <p>
 * {@link HttpException} for the request not having valid JSON.
 * <p>
 * Only the location of the problem is provided. The parse error is not kept, as
 * it can quote the request, such as a password.
 * 
 * @author Daniel Sagenschneider
 */
public class InvalidJsonHttpException extends HttpException {

	/**
	 * Serial version UID.
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * Obtains the description of the problem.
	 * 
	 * @param failure Failure to parse the JSON.
	 * @return Description that does not quote the request.
	 */
	private static String getDescription(JacksonException failure) {
		String description = (failure instanceof StreamReadException) ? "Invalid JSON"
				: "JSON does not match the expected format";
		TokenStreamLocation location = failure.getLocation();
		if ((location != null) && (location.getLineNr() > 0) && (location.getColumnNr() > 0)) {
			description += " at line " + location.getLineNr() + ", column " + location.getColumnNr();
		}
		return description;
	}

	/**
	 * Instantiate.
	 * 
	 * @param failure Failure to parse the JSON.
	 */
	InvalidJsonHttpException(JacksonException failure) {
		super(HttpStatus.BAD_REQUEST, null, getDescription(failure));
	}

}
