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

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import net.officefloor.frame.api.build.Indexed;
import net.officefloor.frame.api.function.ManagedFunctionContext;
import net.officefloor.server.http.HttpMethod;
import net.officefloor.server.http.ServerHttpConnection;

/**
 * {@link WebRouteNode} for a path parameter.
 * 
 * @author Daniel Sagenschneider
 */
public class ParameterWebRouteNode implements WebRouteNode {

	/**
	 * Provides unique identifier for each {@link ParameterWebRouteNode}.
	 */
	private static final AtomicInteger nextNodeId = new AtomicInteger(0);

	/**
	 * Identifier of this {@link ParameterWebRouteNode} for the
	 * {@link WebRouteMatchState}.
	 */
	private final int nodeId = nextNodeId.getAndIncrement();

	/**
	 * Terminating characters for the parameter.
	 */
	private final char[] terminatingCharacters;

	/**
	 * {@link Map} of terminating {@link Character} to {@link StaticWebRouteNode}
	 * instances.
	 */
	private final Map<Character, WebRouteNode[]> characterToChildren;

	/**
	 * {@link LeafWebRouteNode}.
	 */
	private LeafWebRouteNode leafNode;

	/**
	 * Instantiate.
	 * 
	 * @param nodes    Further {@link StaticWebRouteNode} instances.
	 * @param leafNode {@link LeafWebRouteNode} should the parameter finish the
	 *                 path. May be <code>null</code> if parameter is always
	 *                 embedded in middle of the path.
	 */
	public ParameterWebRouteNode(StaticWebRouteNode[] nodes, LeafWebRouteNode leafNode) {
		this.leafNode = leafNode;

		// Create the terminating characters and map to children
		Set<Character> initialCharacters = new HashSet<>();
		Map<Character, List<WebRouteNode>> characterNodesMap = new HashMap<>();
		for (StaticWebRouteNode node : nodes) {
			char initialCharacter = node.getInitialCharacter();

			// Add mapping of child
			List<WebRouteNode> characterNodes = characterNodesMap.get(initialCharacter);
			if (characterNodes == null) {
				characterNodes = new LinkedList<>();
				characterNodesMap.put(initialCharacter, characterNodes);
			}
			characterNodes.add(node);

			// Keep track of all initial characters
			initialCharacters.add(initialCharacter);
		}

		// Determine if able to complete path with parameter
		if (this.leafNode != null) {
			for (char pathEndCharacter : new char[] { '?', '#' }) {

				// Add mapping for path completion
				characterNodesMap.put(pathEndCharacter, Arrays.asList(this.leafNode));

				// Include the path end character
				initialCharacters.add(pathEndCharacter);
			}
		}

		// Create the array of terminating characters (faster matching)
		this.terminatingCharacters = new char[initialCharacters.size()];
		int index = 0;
		for (Character character : initialCharacters) {
			this.terminatingCharacters[index++] = character;
		}

		// Create the map of children
		// (size for ASCII characters to index avoiding collisions)
		this.characterToChildren = new HashMap<>(128);
		for (Character initialCharacter : characterNodesMap.keySet()) {
			List<WebRouteNode> children = characterNodesMap.get(initialCharacter);

			// Load the initial character choice
			WebRouteNode[] childrenArray = children.toArray(new WebRouteNode[children.size()]);
			this.characterToChildren.put(initialCharacter, childrenArray);
		}
	}

	/*
	 * ======================== WebRouteNode ==================
	 */

	@Override
	public WebServicer handle(HttpMethod method, String path, int index, WebRoutePathValue headPathValue,
			ServerHttpConnection connection, ManagedFunctionContext<?, Indexed> context,
			WebRouteMatchState matchState) {

		// Capture starting position of parameter value
		final int parameterStart = index;

		// Determine if already attempted from this position.
		// (Whether matches from here does not depend on the earlier path. Without
		// this, the same matching is repeated for each combination of candidate
		// values of the earlier parameters.)
		// (First parameter of the path is only attempted the once, so need not
		// remember its result.)
		final boolean isRemember = (matchState != null);
		if (!isRemember) {
			matchState = new WebRouteMatchState();
		} else {
			WebServicer notMatched = matchState.getNotMatched(this.nodeId, parameterStart);
			if (notMatched != null) {
				return notMatched;
			}
		}

		// Candidate value of the parameter (start of path to current index)
		final WebRoutePathValue pathValue = new WebRoutePathValue(parameterStart, headPathValue);

		// Loop until match, or end of path
		while (index < path.length()) {

			// Obtain the current character
			char character = path.charAt(index);

			// Determine if terminating character
			for (int c = 0; c < this.terminatingCharacters.length; c++) {
				char terminatingCharacter = this.terminatingCharacters[c];
				if (character == terminatingCharacter) {

					// Candidate parameter value is up to the terminating character
					// (only decoded if the route matches)
					pathValue.end = index;

					// Attempt to terminate parameter
					WebRouteNode[] nodes = this.characterToChildren.get(character);
					WebServicer servicer = WebServicer.getBestMatch(method, path, index,
							pathValue, connection, context, matchState, nodes);
					if (WebServicer.isMatch(servicer)) {
						return servicer; // parameter terminated (route matched)
					}
				}
			}

			// Parameter is within the one segment of the path.
			// (As here, the route does not continue with this segment's end. Leaf
			// then only matches if the rest is ending '/' characters.)
			if (character == '/') {
				break;
			}

			// Increment for next character
			index++;
		}

		// As here, reached end of segment (or path)
		if (this.leafNode != null) {

			// Parameter value is the segment
			pathValue.end = index;

			// Handle by leaf
			WebServicer servicer = this.leafNode.handle(method, path, index, pathValue, connection, context,
					matchState);
			if (isRemember && (!WebServicer.isMatch(servicer))) {
				matchState.setNotMatched(this.nodeId, parameterStart, servicer);
			}
			return servicer;
		}

		// As here, no match
		if (isRemember) {
			matchState.setNotMatched(this.nodeId, parameterStart, WebServicer.NO_MATCH);
		}
		return WebServicer.NO_MATCH;
	}

}
