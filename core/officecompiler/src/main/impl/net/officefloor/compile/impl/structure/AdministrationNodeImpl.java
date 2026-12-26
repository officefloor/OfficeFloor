/*-
 * #%L
 * OfficeCompiler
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

package net.officefloor.compile.impl.structure;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import net.officefloor.compile.administration.AdministrationEscalationType;
import net.officefloor.compile.administration.AdministrationFlowType;
import net.officefloor.compile.administration.AdministrationGovernanceType;
import net.officefloor.compile.administration.AdministrationLoader;
import net.officefloor.compile.administration.AdministrationType;
import net.officefloor.compile.impl.util.CompileUtil;
import net.officefloor.compile.impl.util.LinkUtil;
import net.officefloor.compile.internal.structure.AdministrationNode;
import net.officefloor.compile.internal.structure.AutoWire;
import net.officefloor.compile.internal.structure.AutoWireLink;
import net.officefloor.compile.internal.structure.AutoWirer;
import net.officefloor.compile.internal.structure.BoundManagedObjectNode;
import net.officefloor.compile.internal.structure.CompileContext;
import net.officefloor.compile.internal.structure.LinkObjectNode;
import net.officefloor.compile.internal.structure.LinkTeamNode;
import net.officefloor.compile.internal.structure.ManagedFunctionNode;
import net.officefloor.compile.internal.structure.ManagedObjectExtensionNode;
import net.officefloor.compile.internal.structure.Node;
import net.officefloor.compile.internal.structure.NodeContext;
import net.officefloor.compile.internal.structure.OfficeNode;
import net.officefloor.compile.internal.structure.OfficeObjectNode;
import net.officefloor.compile.internal.structure.OfficeTeamNode;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.administration.source.AdministrationSource;
import net.officefloor.compile.spi.office.AdministerableManagedObject;
import net.officefloor.compile.spi.office.OfficeAdministration;
import net.officefloor.compile.spi.office.OfficeAdministrationEscalation;
import net.officefloor.compile.spi.office.OfficeAdministrationFlow;
import net.officefloor.compile.spi.office.OfficeGovernance;
import net.officefloor.frame.api.administration.Administration;
import net.officefloor.frame.api.administration.AdministrationFactory;
import net.officefloor.frame.api.build.AdministrationBuilder;
import net.officefloor.frame.api.build.DependencyMappingBuilder;
import net.officefloor.frame.api.build.ManagedFunctionBuilder;
import net.officefloor.frame.api.manage.Office;

/**
 * {@link AdministrationNode} implementation.
 * 
 * @author Daniel Sagenschneider
 */
public class AdministrationNodeImpl implements AdministrationNode {

	/**
	 * Name of this {@link OfficeAdministration}.
	 */
	private final String administrationName;

	/**
	 * {@link PropertyList} to source the {@link Administration}.
	 */
	private final PropertyList properties;

	/**
	 * Parent {@link Office}.
	 */
	private final OfficeNode officeNode;

	/**
	 * {@link NodeContext}.
	 */
	private final NodeContext context;

	/**
	 * Initialised state.
	 */
	private InitialisedState state;

	/**
	 * Initialised state.
	 */
	private static class InitialisedState {

		/**
		 * Class name of the {@link AdministrationSource}.
		 */
		private final String administrationSourceClassName;

		/**
		 * {@link AdministrationSource} instance to use. Should this be specified it
		 * overrides the {@link Class}.
		 */
		private final AdministrationSource<?, ?, ?> administrationSource;

		/**
		 * Instantiate.
		 * 
		 * @param administratorSourceClassName Class name of the
		 *                                     {@link AdministrationSource}.
		 * @param administratorSource          {@link AdministrationSource} instance to
		 *                                     use. Should this be specified it
		 *                                     overrides the {@link Class}.
		 */
		public InitialisedState(String administrationSourceClassName,
				AdministrationSource<?, ?, ?> administrationSource) {
			this.administrationSourceClassName = administrationSourceClassName;
			this.administrationSource = administrationSource;
		}
	}

	/**
	 * Listing of {@link AdministerableManagedObject} instances to administer.
	 */
	private final List<AdministerableManagedObject> administeredManagedObjects = new LinkedList<AdministerableManagedObject>();

	/**
	 * Flags whether to auto-wire the {@link AdministerableManagedObject} instances.
	 */
	private boolean isAutoWireExtensions = false;

	/**
	 * {@link AdministrationSource} used to source this {@link AdministrationNode}.
	 */
	private AdministrationSource<?, ?, ?> usedAdministrationSource = null;

	/**
	 * Initiate.
	 * 
	 * @param administrationName Name of this {@link OfficeAdministration}.
	 * @param officeNode         Parent {@link OfficeNode}.
	 * @param context            {@link NodeContext}.
	 */
	/**
	 * Flows by their name.
	 */
	private final Map<String, ResponsibilityFlowNodeImpl> flows = new HashMap<>();

	/**
	 * Escalations by their type.
	 */
	private final Map<String, ResponsibilityFlowNodeImpl> escalations = new HashMap<>();

	/**
	 * {@link OfficeGovernance} instances by the name the {@link Administration}
	 * identifies them.
	 */
	private final Map<String, OfficeGovernance> governances = new HashMap<>();

	public AdministrationNodeImpl(String administrationName, OfficeNode officeNode, NodeContext context) {
		this.administrationName = administrationName;
		this.officeNode = officeNode;
		this.context = context;

		// Create additional objects
		this.properties = this.context.createPropertyList();
	}

	/*
	 * ======================= Node ========================
	 */

	@Override
	public String getNodeName() {
		return this.administrationName;
	}

	@Override
	public String getNodeType() {
		return TYPE;
	}

	@Override
	public String getLocation() {
		return null;
	}

	@Override
	public Node getParentNode() {
		return this.officeNode;
	}

	@Override
	public Node[] getChildNodes() {
		return NodeUtil.getChildNodes(this.flows, this.escalations);
	}

	@Override
	public boolean isInitialised() {
		return (this.state != null);

	}

	@Override
	public void initialise(String administrationSourceClassName, AdministrationSource<?, ?, ?> administrationSource) {
		this.state = NodeUtil.initialise(this, this.context, this.state,
				() -> new InitialisedState(administrationSourceClassName, administrationSource));
	}

	/*
	 * ======================= OfficeAdministration ========================
	 */

	@Override
	public String getOfficeAdministrationName() {
		return this.administrationName;
	}

	@Override
	public void addProperty(String name, String value) {
		this.properties.addProperty(name).setValue(value);
	}

	@Override
	public void administerManagedObject(AdministerableManagedObject managedObject) {

		// Administer the managed object
		this.administeredManagedObjects.add(managedObject);

		// Make office object aware of administration
		if (managedObject instanceof OfficeObjectNode) {
			((OfficeObjectNode) managedObject).addAdministrator(this);
		}
	}

	@Override
	public void enableAutoWireExtensions() {
		this.isAutoWireExtensions = true;
	}

	/*
	 * ===================== AdministrationNode ==============================
	 */

	@Override
	public AdministrationType<?, ?, ?> loadAdministrationType(boolean isLoadingType) {

		// Obtain the administration source
		AdministrationSource<?, ?, ?> administrationSource = this.state.administrationSource;
		if (administrationSource == null) {

			// Obtain the administration source class
			Class<? extends AdministrationSource<?, ?, ?>> administrationSourceClass = this.context
					.getAdministrationSourceClass(this.state.administrationSourceClassName, this);
			if (administrationSourceClass == null) {
				return null; // must obtain source class
			}

			// Obtain the administration source
			administrationSource = CompileUtil.newInstance(administrationSourceClass, AdministrationSource.class, this,
					this.context.getCompilerIssues());
			if (administrationSource == null) {
				return null; // must obtain source
			}
		}

		// Keep track of the administration source
		this.usedAdministrationSource = administrationSource;

		// Load and return the administration type
		AdministrationLoader loader = this.context.getAdministrationLoader(this, isLoadingType);
		return loader.loadAdministrationType(administrationSource, this.properties);
	}

	@Override
	public boolean sourceAdministration(CompileContext compileContext) {

		// Build the administration type
		AdministrationType<?, ?, ?> adminType = compileContext.getOrLoadAdministrationType(this);
		if (adminType == null) {
			return false; // must load type
		}

		// As here, successful
		return true;
	}

	@Override
	public boolean isAutoWireAdministration() {
		return this.isAutoWireExtensions;
	}

	@Override
	public void autoWireExtensions(AutoWirer<ManagedObjectExtensionNode> autoWirer, CompileContext compileContext) {

		// Do no auto wire if already extensions
		if (this.administeredManagedObjects.size() > 0) {
			return;
		}

		// Build the administration type
		AdministrationType<?, ?, ?> adminType = compileContext.getOrLoadAdministrationType(this);
		if (adminType == null) {
			return; // must load type
		}

		// Load the auto-wire extensions
		AutoWireLink<AdministrationNode, ManagedObjectExtensionNode>[] links = autoWirer.getAutoWireLinks(this,
				new AutoWire(adminType.getExtensionType()));
		for (AutoWireLink<AdministrationNode, ManagedObjectExtensionNode> link : links) {
			this.administeredManagedObjects.add(link.getTargetNode(this.officeNode));
		}
	}

	@Override
	public void autoWireTeam(AutoWirer<LinkTeamNode> autoWirer, CompileContext compileContext) {

		// Do not auto wire if already responsible team
		if (this.linkedTeamNode != null) {
			return;
		}

		// Load the source auto-wires
		Set<AutoWire> autoWires = new HashSet<>();
		this.administeredManagedObjects.stream()
				.sorted((a, b) -> CompileUtil.sortCompare(a.getAdministerableManagedObjectName(),
						b.getAdministerableManagedObjectName()))
				.forEachOrdered((administerable) -> LinkUtil.loadAllObjectAutoWires((LinkObjectNode) administerable,
						autoWires, compileContext, this.context.getCompilerIssues()));
		AutoWire[] sourceAutoWires = autoWires.stream().toArray(AutoWire[]::new);

		// No administered objects resolved (e.g. enableAutoWireExtensions() pending) — skip
		if (sourceAutoWires.length == 0) {
			return;
		}

		// Determine if auto wire the team
		AutoWireLink<AdministrationNode, LinkTeamNode> teamLink = autoWirer.findAutoWireLink(this, sourceAutoWires);
		if (teamLink != null) {
			LinkUtil.linkTeamNode(this, teamLink.getTargetNode(this.officeNode), this.context.getCompilerIssues(),
					(link) -> this.linkTeamNode(link));
		}
	}

	@Override
	public void buildPreFunctionAdministration(ManagedFunctionBuilder<?, ?> functionBuilder,
			CompileContext compileContext) {
		this.buildAdministration(compileContext,
				(name, extensionType, factory) -> functionBuilder.preAdminister(name, extensionType, factory));
	}

	@Override
	public void buildPostFunctionAdministration(ManagedFunctionBuilder<?, ?> functionBuilder,
			CompileContext compileContext) {
		this.buildAdministration(compileContext,
				(name, extensionType, factory) -> functionBuilder.postAdminister(name, extensionType, factory));
	}

	@Override
	public void buildPreLoadManagedObjectAdministration(DependencyMappingBuilder dependencyMappingBuilder,
			CompileContext compileContext) {
		this.buildAdministration(compileContext, (name, extensionType, factory) -> dependencyMappingBuilder
				.preLoadAdminister(name, extensionType, factory));
	}

	/**
	 * {@link Function} interface to create the {@link AdministrationBuilder}.
	 */
	private static interface AdministrationBuilderFactory {

		/**
		 * Creates the {@link AdministrationBuilder}.
		 * 
		 * @param administrationName Name of the {@link Administration}.
		 * @param extensionType      Extension type.
		 * @param adminFactory       {@link AdministrationFactory}.
		 * @return {@link AdministrationBuilder}.
		 */
		AdministrationBuilder<?, ?> createAdministrationBuilder(String administrationName, Class<Object> extensionType,
				AdministrationFactory<Object, ?, ?> adminFactory);
	}

	/**
	 * Builds the {@link Administration}.
	 * 
	 * @param compileContext      {@link CompileContext}.
	 * @param adminBuilderFactory {@link AdministrationBuilderFactory}.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private void buildAdministration(CompileContext compileContext, AdministrationBuilderFactory adminBuilderFactory) {

		// Build the administration type
		AdministrationType<?, ?, ?> adminType = compileContext.getOrLoadAdministrationType(this);
		if (adminType == null) {
			return; // must load type
		}

		// Register as possible MBean
		String qualifiedName = this.officeNode.getQualifiedName(this.administrationName);
		compileContext.registerPossibleMBean(AdministrationSource.class, qualifiedName, this.usedAdministrationSource);

		// Obtain the administration details
		Class extension = adminType.getExtensionType();
		AdministrationFactory administrationFactory = adminType.getAdministrationFactory();

		// Create the administration builder
		AdministrationBuilder<?, ?> adminBuilder = adminBuilderFactory
				.createAdministrationBuilder(this.administrationName, extension, administrationFactory);

		// Obtain the office team responsible for this administration
		OfficeTeamNode officeTeam = LinkUtil.findTarget(this, OfficeTeamNode.class, this.context.getCompilerIssues());
		if (officeTeam != null) {
			// Build the team responsible for the administrator
			adminBuilder.setResponsibleTeam(officeTeam.getOfficeTeamName());
		}

		// Administer the managed objects
		for (AdministerableManagedObject administerableManagedObject : this.administeredManagedObjects) {

			// Obtain as link object node
			LinkObjectNode linkObject = (LinkObjectNode) administerableManagedObject;

			// Obtain the managed object
			BoundManagedObjectNode managedObject;
			if (linkObject instanceof BoundManagedObjectNode) {
				// Directly linked to managed object
				managedObject = (BoundManagedObjectNode) linkObject;
			} else {
				// Locate the managed object
				managedObject = LinkUtil.retrieveTarget(linkObject, BoundManagedObjectNode.class,
						this.context.getCompilerIssues());
			}
			if (managedObject == null) {
				continue; // must have managed object
			}

			// Build administration of the managed object
			adminBuilder.administerManagedObject(managedObject.getBoundManagedObjectName());
		}

		// Link the flows
		Set<String> unknownFlowNames = new HashSet<>(this.flows.keySet());
		for (AdministrationFlowType<?> flowType : (AdministrationFlowType<?>[]) adminType.getFlowTypes()) {
			String flowName = flowType.getFlowName();
			unknownFlowNames.remove(flowName);

			// Obtain the function handling the flow
			ResponsibilityFlowNodeImpl flowNode = this.flows.get(flowName);
			if ((flowNode == null) || (!flowNode.isLinked())) {
				this.context.getCompilerIssues().addIssue(this,
						"Flow " + flowName + " of administration " + this.administrationName + " is not linked");
				continue;
			}
			ManagedFunctionNode functionNode = LinkUtil.retrieveTarget(flowNode, ManagedFunctionNode.class,
					this.context.getCompilerIssues());
			if (functionNode == null) {
				continue; // must have function
			}

			// Link the flow
			String functionName = functionNode.getQualifiedFunctionName();
			Enum flowKey = flowType.getKey();
			if (flowKey != null) {
				((AdministrationBuilder) adminBuilder).linkFlow(flowKey, functionName, flowType.getArgumentType(),
						false);
			} else {
				adminBuilder.linkFlow(flowType.getIndex(), functionName, flowType.getArgumentType(), false);
			}
		}
		for (String unknownFlowName : unknownFlowNames) {
			this.context.getCompilerIssues().addIssue(this,
					"Administration " + this.administrationName + " does not have flow " + unknownFlowName);
		}

		// Link the escalations (those not linked are handled by the office)
		Set<String> unknownEscalationTypes = new HashSet<>(this.escalations.keySet());
		for (AdministrationEscalationType escalationType : adminType.getEscalationTypes()) {
			Class<? extends Throwable> escalationClass = escalationType.getEscalationType();
			unknownEscalationTypes.remove(escalationClass.getName());

			// Obtain the function handling the escalation
			ResponsibilityFlowNodeImpl escalationNode = this.escalations.get(escalationClass.getName());
			if ((escalationNode == null) || (!escalationNode.isLinked())) {
				continue; // handled by the office
			}
			ManagedFunctionNode functionNode = LinkUtil.retrieveTarget(escalationNode, ManagedFunctionNode.class,
					this.context.getCompilerIssues());
			if (functionNode == null) {
				continue; // must have function
			}

			// Link the escalation
			adminBuilder.addEscalation(escalationClass, functionNode.getQualifiedFunctionName());
		}
		for (String unknownEscalationType : unknownEscalationTypes) {
			this.context.getCompilerIssues().addIssue(this,
					"Administration " + this.administrationName + " does not escalate " + unknownEscalationType);
		}

		// Link the governance
		Set<String> unknownGovernanceNames = new HashSet<>(this.governances.keySet());
		for (AdministrationGovernanceType<?> governanceType : (AdministrationGovernanceType<?>[]) adminType
				.getGovernanceTypes()) {
			String governanceName = governanceType.getGovernanceName();
			unknownGovernanceNames.remove(governanceName);

			// Obtain the governance
			OfficeGovernance governance = this.governances.get(governanceName);
			if (governance == null) {
				this.context.getCompilerIssues().addIssue(this, "Governance " + governanceName
						+ " of administration " + this.administrationName + " is not linked");
				continue;
			}

			// Link the governance
			Enum governanceKey = governanceType.getKey();
			if (governanceKey != null) {
				((AdministrationBuilder) adminBuilder).linkGovernance(governanceKey,
						governance.getOfficeGovernanceName());
			} else {
				adminBuilder.linkGovernance(governanceType.getIndex(), governance.getOfficeGovernanceName());
			}
		}
		for (String unknownGovernanceName : unknownGovernanceNames) {
			this.context.getCompilerIssues().addIssue(this, "Administration " + this.administrationName
					+ " does not have governance " + unknownGovernanceName);
		}
	}

	@Override
	public OfficeAdministrationFlow getOfficeAdministrationFlow(String flowName) {
		return this.flows.computeIfAbsent(flowName, (name) -> new ResponsibilityFlowNodeImpl(name,
				ResponsibilityFlowNodeImpl.FLOW_TYPE, this, this.context));
	}

	@Override
	public OfficeAdministrationEscalation getOfficeAdministrationEscalation(String escalationType) {
		return this.escalations.computeIfAbsent(escalationType, (name) -> new ResponsibilityFlowNodeImpl(name,
				ResponsibilityFlowNodeImpl.ESCALATION_TYPE, this, this.context));
	}

	@Override
	public void linkGovernance(String governanceName, OfficeGovernance governance) {
		this.governances.put(governanceName, governance);
	}

	/*
	 * ==================== LinkTeamNode ===================================
	 */

	/**
	 * Linked {@link LinkTeamNode}.
	 */
	private LinkTeamNode linkedTeamNode = null;

	@Override
	public boolean linkTeamNode(LinkTeamNode node) {
		return LinkUtil.linkTeamNode(this, node, this.context.getCompilerIssues(),
				(link) -> this.linkedTeamNode = link);
	}

	@Override
	public LinkTeamNode getLinkedTeamNode() {
		return this.linkedTeamNode;
	}

}
