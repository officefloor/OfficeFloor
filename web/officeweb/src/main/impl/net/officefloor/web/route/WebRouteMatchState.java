/*-
 * #%L
 * Web Plug-in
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


package net.officefloor.web.route;

/**
 * <p>
 * State of matching the path of a request to a route.
 * <p>
 * Remembers where a {@link ParameterWebRouteNode} did not match. Whether it
 * matches from an index of the path does not depend on how the earlier part of
 * the path was matched. Therefore, it need only be attempted the once from each
 * index. Otherwise, a path with many candidate values for each parameter has
 * the same matching repeated for each combination of the candidate values.
 * 
 * @author Daniel Sagenschneider
 */
public class WebRouteMatchState {

	/**
	 * Keys identifying the {@link ParameterWebRouteNode} and index into the path.
	 * Lazily created, as most requests match without need of this.
	 */
	private long[] keys = null;

	/**
	 * {@link WebServicer} results (not matching) for the corresponding key.
	 * <code>null</code> indicates no entry.
	 */
	private WebServicer[] results = null;

	/**
	 * Number of entries.
	 */
	private int size = 0;

	/**
	 * Obtains the remembered result of the {@link ParameterWebRouteNode} not
	 * matching from the index.
	 * 
	 * @param nodeId Identifier of the {@link ParameterWebRouteNode}.
	 * @param index  Index into the path.
	 * @return {@link WebServicer} result, or <code>null</code> if not yet attempted.
	 */
	public WebServicer getNotMatched(int nodeId, int index) {
		if (this.keys == null) {
			return null;
		}
		long key = key(nodeId, index);
		int mask = this.keys.length - 1;
		for (int slot = slot(key, mask);; slot = (slot + 1) & mask) {
			WebServicer result = this.results[slot];
			if (result == null) {
				return null; // not attempted
			}
			if (this.keys[slot] == key) {
				return result;
			}
		}
	}

	/**
	 * Remembers the result of the {@link ParameterWebRouteNode} not matching from
	 * the index.
	 * 
	 * @param nodeId Identifier of the {@link ParameterWebRouteNode}.
	 * @param index  Index into the path.
	 * @param result {@link WebServicer} result (not a match).
	 */
	public void setNotMatched(int nodeId, int index, WebServicer result) {

		// Ensure have capacity (at most half full)
		if (this.keys == null) {
			this.keys = new long[16];
			this.results = new WebServicer[16];
		} else if ((this.size * 2) >= this.keys.length) {
			long[] previousKeys = this.keys;
			WebServicer[] previousResults = this.results;
			this.keys = new long[previousKeys.length * 2];
			this.results = new WebServicer[previousKeys.length * 2];
			this.size = 0;
			for (int i = 0; i < previousKeys.length; i++) {
				if (previousResults[i] != null) {
					this.put(previousKeys[i], previousResults[i]);
				}
			}
		}

		// Remember the result
		this.put(key(nodeId, index), result);
	}

	/**
	 * Puts the entry.
	 * 
	 * @param key    Key.
	 * @param result {@link WebServicer} result.
	 */
	private void put(long key, WebServicer result) {
		int mask = this.keys.length - 1;
		for (int slot = slot(key, mask);; slot = (slot + 1) & mask) {
			if (this.results[slot] == null) {
				this.keys[slot] = key;
				this.results[slot] = result;
				this.size++;
				return;
			}
			if (this.keys[slot] == key) {
				this.results[slot] = result;
				return;
			}
		}
	}

	/**
	 * Creates the key.
	 * 
	 * @param nodeId Identifier of the {@link ParameterWebRouteNode}.
	 * @param index  Index into the path.
	 * @return Key.
	 */
	private static long key(int nodeId, int index) {
		return (((long) nodeId) << 32) | (index & 0xffffffffL);
	}

	/**
	 * Obtains the starting slot for the key.
	 * 
	 * @param key  Key.
	 * @param mask Mask for the number of slots.
	 * @return Starting slot.
	 */
	private static int slot(long key, int mask) {
		long hash = key * 0x9E3779B97F4A7C15L;
		return ((int) (hash >>> 32)) & mask;
	}

}
