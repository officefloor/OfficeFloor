/*-
 * #%L
 * OfficeCompiler
 * %%
 * Copyright (C) 2005 - 2026 Daniel Sagenschneider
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

package net.officefloor.compile.impl.structure;

import net.officefloor.compile.impl.util.LinkUtil;
import net.officefloor.compile.internal.structure.LinkFlowNode;
import net.officefloor.compile.internal.structure.Node;
import net.officefloor.compile.internal.structure.NodeContext;
import net.officefloor.compile.spi.office.OfficeAdministration;
import net.officefloor.compile.spi.office.OfficeAdministrationEscalation;
import net.officefloor.compile.spi.office.OfficeAdministrationFlow;
import net.officefloor.compile.spi.office.OfficeGovernance;
import net.officefloor.compile.spi.office.OfficeGovernanceEscalation;
import net.officefloor.compile.spi.office.OfficeGovernanceFlow;

/**
 * {@link LinkFlowNode} for a flow or escalation of an {@link OfficeGovernance}
 * or {@link OfficeAdministration}.
 * 
 * @author Daniel Sagenschneider
 */
public class ResponsibilityFlowNodeImpl implements LinkFlowNode, OfficeGovernanceFlow, OfficeGovernanceEscalation,
		OfficeAdministrationFlow, OfficeAdministrationEscalation {

	/**
	 * Type of {@link Node} for a flow.
	 */
	public static final String FLOW_TYPE = "Responsibility Flow";

	/**
	 * Type of {@link Node} for an escalation.
	 */
	public static final String ESCALATION_TYPE = "Responsibility Escalation";

	/**
	 * Name of the flow or type of the escalation.
	 */
	private final String name;

	/**
	 * Type of this {@link Node}.
	 */
	private final String nodeType;

	/**
	 * Parent {@link Node}.
	 */
	private final Node parent;

	/**
	 * {@link NodeContext}.
	 */
	private final NodeContext context;

	/**
	 * Linked {@link LinkFlowNode}.
	 */
	private LinkFlowNode linkedFlowNode;

	/**
	 * Instantiate.
	 * 
	 * @param name     Name of the flow or type of the escalation.
	 * @param nodeType Type of this {@link Node}.
	 * @param parent   Parent {@link Node}.
	 * @param context  {@link NodeContext}.
	 */
	public ResponsibilityFlowNodeImpl(String name, String nodeType, Node parent, NodeContext context) {
		this.name = name;
		this.nodeType = nodeType;
		this.parent = parent;
		this.context = context;
	}

	/**
	 * Indicates if linked.
	 * 
	 * @return <code>true</code> if linked.
	 */
	public boolean isLinked() {
		return (this.linkedFlowNode != null);
	}

	/*
	 * ========================= Node ==============================
	 */

	@Override
	public String getNodeName() {
		return this.name;
	}

	@Override
	public String getNodeType() {
		return this.nodeType;
	}

	@Override
	public String getLocation() {
		return null;
	}

	@Override
	public Node getParentNode() {
		return this.parent;
	}

	@Override
	public Node[] getChildNodes() {
		return NodeUtil.getChildNodes();
	}

	@Override
	public boolean isInitialised() {
		return true; // nothing further to initialise
	}

	/*
	 * ====================== LinkFlowNode =========================
	 */

	@Override
	public boolean linkFlowNode(LinkFlowNode node) {
		return LinkUtil.linkFlowNode(this, node, this.context.getCompilerIssues(),
				(link) -> this.linkedFlowNode = link);
	}

	@Override
	public LinkFlowNode getLinkedFlowNode() {
		return this.linkedFlowNode;
	}

	/*
	 * ================== Office flows / escalations ===============
	 */

	@Override
	public String getOfficeGovernanceFlowName() {
		return this.name;
	}

	@Override
	public String getOfficeGovernanceEscalationType() {
		return this.name;
	}

	@Override
	public String getOfficeAdministrationFlowName() {
		return this.name;
	}

	@Override
	public String getOfficeAdministrationEscalationType() {
		return this.name;
	}

}
