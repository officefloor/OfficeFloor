/*-
 * #%L
 * Composition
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

package net.officefloor.activity.compose.section;

import net.officefloor.activity.compose.ComposeConfiguration;
import net.officefloor.activity.compose.CompositionConfiguration;
import net.officefloor.frame.impl.construct.escalation.EscalationFlowFactory;
import tools.jackson.databind.JsonNode;
import net.officefloor.activity.compose.FunctionConfiguration;
import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeEmployer;
import net.officefloor.activity.procedure.Procedure;
import net.officefloor.activity.procedure.ProcedureEscalationType;
import net.officefloor.activity.procedure.ProcedureFlowType;
import net.officefloor.activity.procedure.ProcedureLoader;
import net.officefloor.activity.procedure.ProcedureObjectType;
import net.officefloor.activity.procedure.ProcedureType;
import net.officefloor.activity.procedure.build.ProcedureArchitect;
import net.officefloor.activity.procedure.build.ProcedureEmployer;
import net.officefloor.compile.impl.properties.PropertyListImpl;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.section.SectionInputType;
import net.officefloor.compile.section.SectionObjectType;
import net.officefloor.compile.section.SectionOutputType;
import net.officefloor.compile.section.SectionType;
import net.officefloor.compile.spi.office.OfficeGovernance;
import net.officefloor.compile.spi.office.OfficeSectionInput;
import net.officefloor.compile.spi.section.SectionDesigner;
import net.officefloor.compile.spi.section.SectionInput;
import net.officefloor.compile.spi.section.SectionObject;
import net.officefloor.compile.spi.section.SectionOutput;
import net.officefloor.compile.spi.section.SubSection;
import net.officefloor.compile.spi.section.SubSectionInput;
import net.officefloor.compile.spi.section.SubSectionOutput;
import net.officefloor.compile.spi.section.source.SectionSource;
import net.officefloor.compile.spi.section.source.SectionSourceContext;
import net.officefloor.compile.spi.section.source.impl.AbstractSectionSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * {@link net.officefloor.compile.spi.section.source.SectionSource} for
 */
public class ComposeSectionSource extends AbstractSectionSource {

    /**
     * Links flow to handler based on configuration.
     *
     * @param configuration              Configuration of flow to handler function.
     * @param compositionConfiguration   {@link CompositionConfiguration} for composition escalation handling. Should be <code>null</code> for flow handling.
     * @param flowTypes                  Flow types.
     * @param getFlowName                Means to obtain flow name from flow type.
     * @param getHandler                 Obtains the handler for the configured handler name.
     * @param link                       Links the flow to the handler.
     * @param nonConfiguredFlowHandler   Invoked for flows not configured.
     * @param noHandlerAvailable         Invoked if <code>null</code> handler provided for flow.
     * @param extraConfiguredFlowHandler Invoked for configuration of a flow that does not exist in the flow types.
     * @param <F>                        Flow type.
     * @param <H>                        Handler type.
     */
    public static <F, H> void link(Map<String, String> configuration, CompositionConfiguration compositionConfiguration,
                                   F[] flowTypes, Function<F, String> getFlowName, Function<String, H> getHandler,
                                   BiConsumer<F, H> link,
                                   Consumer<F> nonConfiguredFlowHandler, BiConsumer<F, String> noHandlerAvailable,
                                   BiConsumer<String, String> extraConfiguredFlowHandler) {
        link(configuration, compositionConfiguration, flowTypes, getFlowName, getHandler, link,
                nonConfiguredFlowHandler, noHandlerAvailable, extraConfiguredFlowHandler, null, null);
    }

    /**
     * <p>
     * Links flow to handler based on configuration.
     * <p>
     * When able to load classes, the flow is an escalation that is handled by the most specific configured
     * escalation type it is assignable to. The configuration is used before that of the {@link CompositionConfiguration}.
     *
     * @param configuration              Configuration of flow to handler function.
     * @param compositionConfiguration   {@link CompositionConfiguration} for composition escalation handling. Should be <code>null</code> for flow handling.
     * @param flowTypes                  Flow types.
     * @param getFlowName                Means to obtain flow name from flow type.
     * @param getHandler                 Obtains the handler for the configured handler name.
     * @param link                       Links the flow to the handler.
     * @param nonConfiguredFlowHandler   Invoked for flows not configured.
     * @param noHandlerAvailable         Invoked if <code>null</code> handler provided for flow.
     * @param extraConfiguredFlowHandler Invoked for configuration of a flow that does not exist in the flow types.
     * @param loadOptionalClass          Loads the {@link Class} by name (<code>null</code> if unknown). May be <code>null</code> to only match by name.
     * @param usedCompositionEscalation  Invoked with each escalation type of the {@link CompositionConfiguration} able to handle a flow (even if more specific configuration handles it). May be <code>null</code>.
     * @param <F>                        Flow type.
     * @param <H>                        Handler type.
     */
    public static <F, H> void link(Map<String, String> configuration, CompositionConfiguration compositionConfiguration,
                                   F[] flowTypes, Function<F, String> getFlowName, Function<String, H> getHandler,
                                   BiConsumer<F, H> link,
                                   Consumer<F> nonConfiguredFlowHandler, BiConsumer<F, String> noHandlerAvailable,
                                   BiConsumer<String, String> extraConfiguredFlowHandler,
                                   Function<String, Class<?>> loadOptionalClass,
                                   Consumer<String> usedCompositionEscalation) {

        // Obtain the specific configuration
        Map<String, String> specific = (configuration != null) ? configuration : Collections.emptyMap();

        // Obtain the composition escalation configuration (if available)
        Map<String, String> compositionEscalations = (compositionConfiguration != null) ? compositionConfiguration.getEscalations() : null;
        Map<String, String> general = (compositionEscalations != null) ? compositionEscalations : Collections.emptyMap();

        // Capture all specific configuration to determine extra configured
        Set<String> trackConfiguration = new HashSet<>(specific.keySet());

        // Configure the links
        for (F flowType : flowTypes) {
            String flowName = getFlowName.apply(flowType);

            // Flag the composition escalations able to handle the flow (even if not the one to handle it)
            if (usedCompositionEscalation != null) {
                for (String generalName : general.keySet()) {
                    if (matchConfiguredName(flowName, Collections.singleton(generalName), loadOptionalClass) != null) {
                        usedCompositionEscalation.accept(generalName);
                    }
                }
            }

            // Determine handler (specific configuration before that of the composition)
            String handlerName = null;
            String specificName = matchConfiguredName(flowName, specific.keySet(), loadOptionalClass);
            if (specificName != null) {
                handlerName = specific.get(specificName);
                trackConfiguration.remove(specificName);

            } else {
                String generalName = matchConfiguredName(flowName, general.keySet(), loadOptionalClass);
                if (generalName != null) {
                    handlerName = general.get(generalName);
                }
            }

            // Link the handler
            if (handlerName == null) {
                // Handler for flow not configured
                nonConfiguredFlowHandler.accept(flowType);

            } else {
                // Link flow to handler (if handler available)
                H handler = getHandler.apply(handlerName);
                if (handler == null) {
                    // No handler available for the flow
                    noHandlerAvailable.accept(flowType, handlerName);

                } else {
                    // Link flow to handler
                    link.accept(flowType, handler);
                }
            }
        }

        // Flag any extra specific configurations (in deterministic order)
        for (String flowName : new ArrayList<>(trackConfiguration).stream().sorted().toList()) {
            extraConfiguredFlowHandler.accept(flowName, specific.get(flowName));
        }
    }

    /**
     * Obtains the configured name that handles the flow.
     *
     * @param flowName          Name of the flow. For an escalation, the name of its type.
     * @param configuredNames   Configured names.
     * @param loadOptionalClass Loads the {@link Class} by name (<code>null</code> if unknown). May be <code>null</code> to only match by name.
     * @return Configured name to handle the flow. <code>null</code> if none.
     */
    private static String matchConfiguredName(String flowName, Set<String> configuredNames, Function<String, Class<?>> loadOptionalClass) {

        // Same name always matches
        if (configuredNames.contains(flowName)) {
            return flowName;
        }

        // Determine if escalation type
        Class<?> escalationType = (loadOptionalClass != null) ? loadOptionalClass.apply(flowName) : null;
        if (escalationType == null) {
            return null;
        }

        // Match to the most specific escalation type configured
        String matchedName = null;
        Class<?> matchedType = null;
        for (String configuredName : configuredNames) {
            Class<?> configuredType = loadOptionalClass.apply(configuredName);
            if ((configuredType != null) && (configuredType.isAssignableFrom(escalationType))
                    && ((matchedType == null) || (EscalationFlowFactory.SPECIFIC_TO_GENERIC.compare(configuredType, matchedType) < 0))) {
                matchedName = configuredName;
                matchedType = configuredType;
            }
        }
        return matchedName;
    }

    /**
     * {@link ComposeConfiguration}.
     */
    private final ComposeConfiguration composeConfiguration;

    /**
     * Names of the functions to be accessible externally with handler should function not be configured.
     */
    private final Map<String, Consumer<String>> externalAccessedFunctions = new HashMap<>();

    /**
     * Names of the <code>composition</code> content that is read, and therefore understood.
     */
    private final Set<String> readCompositionContentNames = new HashSet<>();

    /**
     * Escalation types configured on the <code>composition</code> that are able to handle an escalation.
     */
    private final Set<String> usedCompositionEscalations = new HashSet<>();

    /**
     * Instantiate.
     *
     * @param composeConfig {@link ComposeConfiguration}.
     */
    public ComposeSectionSource(ComposeConfiguration composeConfig) {
        this.composeConfiguration = composeConfig;
    }

    /**
     * Flags a composed function is to be externally accessed.
     *
     * @param functionName        Name of function to externally expose.
     * @param handleNotConfigured {@link Consumer} to handle the function not being configured.
     */
    public void addExternalAccessFunction(String functionName, Consumer<String> handleNotConfigured) {
        this.externalAccessedFunctions.put(functionName, handleNotConfigured);
    }

    /**
     * <p>
     * Flags the <code>composition</code> content is read.
     * <p>
     * Content of the <code>composition</code> that is not read by the time this section is sourced is not understood,
     * so is reported as an issue (rather than being ignored).
     *
     * @param contentName Name of the <code>composition</code> content read.
     */
    public void addReadCompositionContent(String contentName) {
        this.readCompositionContentNames.add(contentName);
    }

    /**
     * <p>
     * Flags the escalation type configured on the <code>composition</code> is able to handle an escalation
     * (even if more specific configuration handles it).
     * <p>
     * Escalation types of the <code>composition</code> able to handle nothing by the end of sourcing this section
     * are reported as an issue.
     *
     * @param escalationType Escalation type as configured on the <code>composition</code>.
     */
    public void addUsedCompositionEscalation(String escalationType) {
        this.usedCompositionEscalations.add(escalationType);
    }

    /*
     * ==================== SectionSource ===========================
     */

    @Override
    protected void loadSpecification(SpecificationContext specificationContext) {
        // No specification
    }

    @Override
    public void sourceSection(SectionDesigner sectionDesigner, SectionSourceContext sectionSourceContext) throws Exception {

        // Ensure all composition content is understood (in deterministic order)
        CompositionConfiguration composition = this.composeConfiguration.getComposition();
        Map<String, JsonNode> compositionContent = (composition != null) ? composition.getAllowOtherMetaData() : null;
        if (compositionContent != null) {
            for (String contentName : compositionContent.keySet().stream().sorted().toList()) {
                if (!this.readCompositionContentNames.contains(contentName)) {
                    sectionDesigner.addIssue("Unknown composition configuration \"" + contentName + "\"");
                }
            }
        }

        // Create the procedure architect
        ProcedureLoader procedureLoader = ProcedureEmployer.employProcedureLoader(sectionDesigner, sectionSourceContext);
        ProcedureArchitect<SubSection> procedureArchitect = ProcedureEmployer.employProcedureDesigner(sectionDesigner, sectionSourceContext);

        // Capture the initial procedure
        String serviceName = this.composeConfiguration.getStart();

        // Load the composed functions
        Map<String, ComposedFunction> functions = new HashMap<>();
        Map<String, SectionObject> externalObjects = new HashMap<>();
        for (String functionName : this.composeConfiguration.getFunctions().keySet()) {
            FunctionConfiguration functionConfiguration = this.composeConfiguration.getFunctions().get(functionName);

            // Obtain details of function
            ComposedFunction composedFunction;
            String className = functionConfiguration.getClassName();
            String procedureSource = functionConfiguration.getProcedure();
            if (className != null) {

                // Capture the composed function
                composedFunction = ComposeSectionSource.loadProcedure(functionName, className,
                        functionConfiguration, sectionDesigner, sectionSourceContext,
                        procedureLoader, procedureArchitect, externalObjects);
                functions.put(functionName, composedFunction);

            } else if (procedureSource != null) {

                // Capture the composed function (custom procedure source)
                composedFunction = ComposeSectionSource.loadCustomProcedure(functionName, procedureSource,
                        functionConfiguration, sectionDesigner, sectionSourceContext,
                        procedureLoader, procedureArchitect, externalObjects);
                functions.put(functionName, composedFunction);

            } else if (functionConfiguration.getSource() == null) {

                // Nothing configured to provide the function
                throw sectionDesigner.addIssue("Function " + functionName + " must configure one of class, procedure or source");

            } else {

                // Capture the composed function
                composedFunction = ComposeSectionSource.loadSectionSource(functionName, functionConfiguration,
                        sectionDesigner, sectionSourceContext, externalObjects);
                functions.put(functionName, composedFunction);
            }
        }

        // SectionOutputs created for #-prefixed external input references (deduplicated by name)
        Map<String, SectionOutput> externalSectionOutputs = new HashMap<>();

        // SectionOutputs created for unhandled escalations (deduplicated by type name)
        Map<String, SectionOutput> sectionEscalations = new HashMap<>();

        // Map composition (following deterministic order)
        for (String composedFunctionName : new ArrayList<>(functions.keySet()).stream().sorted().toList()) {
            ComposedFunction composedFunction = functions.get(composedFunctionName);

            // Determine if next
            String next = composedFunction.getConfiguration().getNext();
            if ((next != null) && (!next.isEmpty())) {

                if (next.startsWith(ComposeEmployer.ADDED_INPUT_PREFIX)) {
                    // External input reference — route via a SectionOutput
                    String outputName = next.substring(ComposeEmployer.ADDED_INPUT_PREFIX.length());
                    SectionOutput externalOutput = externalSectionOutputs.computeIfAbsent(outputName,
                            (name) -> sectionDesigner.addSectionOutput(name, null, false));
                    sectionDesigner.link(composedFunction.getNextOutput(), externalOutput);

                } else {
                    // Obtain the next procedure
                    ComposedFunction nextFunction = functions.get(next);
                    if (nextFunction == null) {
                        // Unknown next function
                        sectionDesigner.addIssue("Function " + composedFunctionName + " has next configured to unknown function " + next);

                    } else {
                        // Map to procedure
                        sectionDesigner.link(composedFunction.getNextOutput(), nextFunction.getInput());
                    }
                }
            }

            // Map flow outputs
            link(composedFunction.getConfiguration().getOutputs(), null,
                    composedFunction.getOutputs(), ComposedFunctionOutput::getOutputName,
                    (handlerName) -> {
                        ComposedFunction handlingFunction = functions.get(handlerName);
                        return (handlingFunction != null) ? handlingFunction.getInput() : null;
                    }, (functionOutput, input) -> {
                        sectionDesigner.link(composedFunction.getOutput(functionOutput.getOutputName()), input);
                    }, (flowName) -> {
                        sectionDesigner.addIssue("Function " + composedFunctionName + " has output " + flowName + " but it is not configured");
                    }, (functionOutput, handlerName) -> {
                        if (handlerName.startsWith(ComposeEmployer.ADDED_INPUT_PREFIX)) {
                            // External input reference — route via a SectionOutput
                            String outputName = handlerName.substring(ComposeEmployer.ADDED_INPUT_PREFIX.length());
                            SectionOutput externalOutput = externalSectionOutputs.computeIfAbsent(outputName,
                                    (name) -> sectionDesigner.addSectionOutput(name, functionOutput.getArgumentType(), false));
                            sectionDesigner.link(composedFunction.getOutput(functionOutput.getOutputName()), externalOutput);
                        } else {
                            sectionDesigner.addIssue("Function " + composedFunctionName + " has output " + functionOutput.getOutputName() + " that is configured to unknown function " + handlerName);
                        }
                    }, (flowName, handlerName) -> {
                        sectionDesigner.addIssue("Function " + composedFunctionName + " configures output " + flowName + " but it does not output the flow");
                    });

            // Map escalations
            link(composedFunction.getConfiguration().getEscalations(), composeConfiguration.getComposition(),
                    composedFunction.getEscalations(), ComposedFunctionOutput::getOutputName,
                    (handlerName) -> {
                        ComposedFunction handlingFunction = functions.get(handlerName);
                        return (handlingFunction != null) ? handlingFunction.getInput() : null;
                    }, (functionOutput, input) -> {
                        sectionDesigner.link(composedFunction.getOutput(functionOutput.getOutputName()), input);
                    }, (functionOutput) -> {
                        // Unhandled escalation to be escalated out of section
                        SectionOutput escalation = sectionEscalations.computeIfAbsent(functionOutput.getOutputName(), (key) -> {
                            return sectionDesigner.addSectionOutput(functionOutput.getOutputName(), functionOutput.getArgumentType(), true);
                        });
                        sectionDesigner.link(composedFunction.getOutput(functionOutput.getOutputName()), escalation);
                    }, (functionOutput, handlerName) -> {
                        sectionDesigner.addIssue("Function " + composedFunctionName + " has escalation " + functionOutput.getOutputName() + " that is configured to unknown function " + handlerName);
                    }, (flowName, handlerName) -> {
                        sectionDesigner.addIssue("Function " + composedFunctionName + " configures escalation " + flowName + " but it does not escalate " + flowName);
                    }, sectionSourceContext::loadOptionalClass, this::addUsedCompositionEscalation);
        }

        // Ensure all escalations of the composition are able to handle an escalation (in deterministic order)
        Map<String, String> compositionEscalations = (composition != null) ? composition.getEscalations() : null;
        if (compositionEscalations != null) {
            for (String escalationType : compositionEscalations.keySet().stream().sorted().toList()) {
                if (!this.usedCompositionEscalations.contains(escalationType)) {
                    sectionDesigner.addIssue("Composition configures escalation " + escalationType + " but "
                            + ((sectionSourceContext.loadOptionalClass(escalationType) == null) ? "it is an unknown class" : "nothing escalates it"));
                }
            }
        }

        // Include the start function for external access
        String startFunctionName = composeConfiguration.getStart();
        if (startFunctionName != null) {
            this.externalAccessedFunctions.put(composeConfiguration.getStart(), (start) -> {
                sectionDesigner.addIssue("Invalid configuration as start function " + start + " is not configured");
            });
        }

        // Make necessary functions accessible externally (in deterministic order)
        for (String externalAccessFunctionName : new ArrayList<>(this.externalAccessedFunctions.keySet()).stream().sorted().toList()) {

            // Obtain the function
            ComposedFunction accessedFunction = functions.get(externalAccessFunctionName);
            if (accessedFunction == null) {
                // Flag handler function does not exist
                Consumer<String> handleNotConfigured = this.externalAccessedFunctions.get(externalAccessFunctionName);
                if (handleNotConfigured != null) {
                    handleNotConfigured.accept(externalAccessFunctionName);
                }

            } else {
                // Make available externally
                SectionInput externalInput = sectionDesigner.addSectionInput(externalAccessFunctionName,
                        accessedFunction.getParameterType());
                sectionDesigner.link(externalInput, accessedFunction.getInput());
            }
        }
    }

    private static interface ComposedFunction {
        FunctionConfiguration getConfiguration();
        SubSectionInput getInput();
        String getParameterType();
        SubSectionOutput getNextOutput();
        ComposedFunctionOutput[] getOutputs();
        ComposedFunctionOutput[] getEscalations();
        SubSectionOutput getOutput(String outputName);
    }

    private static class ComposedFunctionOutput {

        private final String outputName;

        private final String argumentType;

        public ComposedFunctionOutput(String outputName, String argumentType) {
            this.outputName = outputName;
            this.argumentType = argumentType;
        }

        public String getOutputName() {
            return this.outputName;
        }

        public String getArgumentType() {
            return this.argumentType;
        }
    }

    /**
     * Ensures the keys are not configured, as they are not used by the means providing the function.
     *
     * @param functionName    Name of the function.
     * @param key             Key deciding the means providing the function.
     * @param sectionDesigner {@link SectionDesigner}.
     * @param keysAndValues   Pairs of key and its configured value.
     */
    private static void ensureNotConfigured(String functionName, String key, SectionDesigner sectionDesigner, String... keysAndValues) {
        List<String> conflicts = new ArrayList<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            if (keysAndValues[i + 1] != null) {
                conflicts.add(keysAndValues[i]);
            }
        }
        if (!conflicts.isEmpty()) {
            throw sectionDesigner.addIssue("Function " + functionName + " is configured with " + key
                    + ", so may not also configure " + String.join(", ", conflicts));
        }
    }

    /**
     * Loads the properties for the procedure.
     *
     * @param functionName          Name of the function.
     * @param functionConfiguration {@link FunctionConfiguration}.
     * @param sectionSourceContext  {@link SectionSourceContext}.
     * @return {@link PropertyList} for the procedure.
     */
    private static PropertyList loadProcedureProperties(String functionName, FunctionConfiguration functionConfiguration,
                                                        SectionSourceContext sectionSourceContext) {
        PropertyList properties = sectionSourceContext.createPropertyList();

        // Load procedure properties from context (convention: "{functionName}.procedure.{propertyName}")
        String procedurePropertyPrefix = functionName + ".procedure.";
        for (String propName : sectionSourceContext.getPropertyNames()) {
            if (propName.startsWith(procedurePropertyPrefix)) {
                String propKey = propName.substring(procedurePropertyPrefix.length());
                properties.addProperty(propKey).setValue(sectionSourceContext.getProperty(propName));
            }
        }

        // Load inline properties from YAML (as fallback if not already set from context)
        Map<String, String> configProperties = functionConfiguration.getProperties();
        if (configProperties != null) {
            for (Map.Entry<String, String> entry : configProperties.entrySet()) {
                if (properties.getProperty(entry.getKey()) == null) {
                    properties.addProperty(entry.getKey()).setValue(entry.getValue());
                }
            }
        }
        return properties;
    }

    private static ComposedFunction loadProcedure(String functionName, String className, FunctionConfiguration functionConfiguration,
                               SectionDesigner sectionDesigner, SectionSourceContext sectionSourceContext,
                               ProcedureLoader procedureLoader, ProcedureArchitect<SubSection> procedureArchitect,
                               Map<String, SectionObject> externalObjects) {

        // Ensure the class available
        sectionSourceContext.loadClass(className);

        // Class is the only means configured to provide the function
        ensureNotConfigured(functionName, "class", sectionDesigner,
                "procedure", functionConfiguration.getProcedure(), "resource", functionConfiguration.getResource(),
                "source", functionConfiguration.getSource(), "location", functionConfiguration.getLocation(),
                "input", functionConfiguration.getInput());

        // Obtain the method names (overloads and bridge methods list the name again)
        Procedure[] procedureOptions = procedureLoader.listProcedures(className);
        List<String> methodNames = (procedureOptions == null) ? List.of()
                : Arrays.stream(procedureOptions).map(Procedure::getProcedureName).distinct().toList();

        // Determine the method name
        String methodName = functionConfiguration.getMethod();
        if (methodName != null) {
            // Never run a method other than the one configured
            if (!methodNames.contains(methodName)) {
                throw sectionDesigner.addIssue("Method " + methodName + " not found for " + functionName
                        + " (" + className + " has public methods: " + String.join(", ", methodNames) + ")");
            }
        } else if (methodNames.size() == 1) {
            // Use the only method
            methodName = methodNames.get(0);
        } else {
            throw sectionDesigner.addIssue("Require configuring method for " + functionName
                    + " (" + className + ") as it contains multiple public methods ("
                    + String.join(", ", methodNames) + ")");
        }

        // Load the properties
        PropertyList properties = loadProcedureProperties(functionName, functionConfiguration, sectionSourceContext);

        // Determine if next
        String next = functionConfiguration.getNext();
        boolean isNext = ((next != null) && (!next.isEmpty()));

        // Load the procedure
        SubSection procedure = procedureArchitect.addProcedure(functionName, className, "Class", methodName, isNext, properties);

        // Load the procedure type
        ProcedureType procedureType = procedureLoader.loadProcedureType(className, "Class", methodName, properties);

        // Load the object dependencies
        for (ProcedureObjectType procedureObjectType : procedureType.getObjectTypes()) {

            // Create object name (with focus of auto-wiring the object dependencies)
            String objectType = procedureObjectType.getObjectType().getName();
            String objectTypeQualifier = procedureObjectType.getTypeQualifier();
            String objectName = ((objectTypeQualifier != null) ? objectTypeQualifier + "_" : "") + objectType;

            // Obtain the external object
            SectionObject externalObject = externalObjects.computeIfAbsent(objectName, (key) -> {
                SectionObject object = sectionDesigner.addSectionObject(objectName, objectType);
                if (objectTypeQualifier != null) {
                    object.setTypeQualifier(objectTypeQualifier);
                }
                return object;
            });

            // Link object
            sectionDesigner.link(procedure.getSubSectionObject(procedureObjectType.getObjectName()), externalObject);
        }

        // Return the composed function
        return new ProcedureComposedFunction(functionConfiguration, procedureType, procedure);
    }

    /**
     * Composed function for a {@link Procedure}.
     */
    private static class ProcedureComposedFunction implements ComposedFunction {

        private final FunctionConfiguration functionConfiguration;

        private final ProcedureType procedureType;

        private final SubSection procedure;

        private final ComposedFunctionOutput[] outputs;

        private final ComposedFunctionOutput[] escalations;

        public ProcedureComposedFunction(FunctionConfiguration functionConfiguration, ProcedureType procedureType, SubSection procedure) {
            this.functionConfiguration = functionConfiguration;
            this.procedureType = procedureType;
            this.procedure = procedure;

            // Create the outputs and escalations
            this.outputs = Arrays.asList(procedureType.getFlowTypes())
                    .stream().map((flowType) -> {
                        Class<?> argumentType = flowType.getArgumentType();
                        return new ComposedFunctionOutput(flowType.getFlowName(), (argumentType != null) ? argumentType.getName() : null);
                    }).toArray(ComposedFunctionOutput[]::new);
            this.escalations = Arrays.asList(procedureType.getEscalationTypes())
                    .stream().map((escalationType) -> {
                        Class<?> type = escalationType.getEscalationType();
                        return new ComposedFunctionOutput(escalationType.getEscalationName(), (type != null) ? type.getName() : null);
                    }).toArray(ComposedFunctionOutput[]::new);
        }

        /*
         * ================ ComposeFunction ===================
         */

        @Override
        public FunctionConfiguration getConfiguration() {
            return this.functionConfiguration;
        }

        @Override
        public SubSectionInput getInput() {
            return this.procedure.getSubSectionInput(ProcedureArchitect.INPUT_NAME);
        }

        @Override
        public String getParameterType() {
            Class<?> parameterType = this.procedureType.getParameterType();
            return (parameterType != null) ? parameterType.getName() : null;
        }

        @Override
        public SubSectionOutput getNextOutput() {
            return this.procedure.getSubSectionOutput(ProcedureArchitect.NEXT_OUTPUT_NAME);
        }

        @Override
        public ComposedFunctionOutput[] getOutputs() {
            return this.outputs;
        }

        @Override
        public ComposedFunctionOutput[] getEscalations() {
            return this.escalations;
        }

        @Override
        public SubSectionOutput getOutput(String outputName) {
            return this.procedure.getSubSectionOutput(outputName);
        }
    }

    private static ComposedFunction loadCustomProcedure(String functionName, String procedureSourceName,
                               FunctionConfiguration functionConfiguration,
                               SectionDesigner sectionDesigner, SectionSourceContext sectionSourceContext,
                               ProcedureLoader procedureLoader, ProcedureArchitect<SubSection> procedureArchitect,
                               Map<String, SectionObject> externalObjects) {

        // Procedure is the only means configured to provide the function
        ensureNotConfigured(functionName, "procedure", sectionDesigner,
                "source", functionConfiguration.getSource(), "location", functionConfiguration.getLocation(),
                "input", functionConfiguration.getInput());

        // Resource is optional for custom procedure sources
        String resource = functionConfiguration.getResource();

        // Determine the method name
        String methodName = functionConfiguration.getMethod();
        if (methodName == null) {
            Procedure[] allProcedures = procedureLoader.listProcedures(resource);
            Procedure[] sourceProcedures = Arrays.stream(allProcedures)
                    .filter(p -> procedureSourceName.equals(p.getServiceName()))
                    .toArray(Procedure[]::new);
            if (sourceProcedures.length == 1) {
                methodName = sourceProcedures[0].getProcedureName();
            } else {
                throw sectionDesigner.addIssue("Require configuring method for " + functionName
                        + " (procedure source: " + procedureSourceName + ") as it contains multiple procedures ("
                        + Arrays.stream(sourceProcedures).map(Procedure::getProcedureName).collect(Collectors.joining(", ")) + ")");
            }
        }

        // Determine if next
        String next = functionConfiguration.getNext();
        boolean isNext = ((next != null) && (!next.isEmpty()));

        // Load the procedure (never dropping the properties configured)
        PropertyList properties = loadProcedureProperties(functionName, functionConfiguration, sectionSourceContext);
        SubSection procedure = procedureArchitect.addProcedure(functionName, resource, procedureSourceName, methodName, isNext, properties);

        // Load the procedure type
        ProcedureType procedureType = procedureLoader.loadProcedureType(resource, procedureSourceName, methodName, properties);

        // Load the object dependencies
        for (ProcedureObjectType procedureObjectType : procedureType.getObjectTypes()) {
            String objectType = procedureObjectType.getObjectType().getName();
            String objectTypeQualifier = procedureObjectType.getTypeQualifier();
            String objectName = ((objectTypeQualifier != null) ? objectTypeQualifier + "_" : "") + objectType;
            SectionObject externalObject = externalObjects.computeIfAbsent(objectName, (key) -> {
                SectionObject object = sectionDesigner.addSectionObject(objectName, objectType);
                if (objectTypeQualifier != null) {
                    object.setTypeQualifier(objectTypeQualifier);
                }
                return object;
            });
            sectionDesigner.link(procedure.getSubSectionObject(procedureObjectType.getObjectName()), externalObject);
        }

        return new ProcedureComposedFunction(functionConfiguration, procedureType, procedure);
    }

    private static ComposedFunction loadSectionSource(String functionName, FunctionConfiguration functionConfiguration,
                               SectionDesigner sectionDesigner, SectionSourceContext sectionSourceContext,
                               Map<String, SectionObject> externalObjects) {

        // Section is the only means configured to provide the function
        ensureNotConfigured(functionName, "source", sectionDesigner,
                "method", functionConfiguration.getMethod(), "resource", functionConfiguration.getResource());

        String sectionSourceClassName = functionConfiguration.getSource();
        String location = functionConfiguration.getLocation();

        // Build the properties
        PropertyList properties = new PropertyListImpl();
        Map<String, String> configProperties = functionConfiguration.getProperties();
        if (configProperties != null) {
            for (Map.Entry<String, String> entry : configProperties.entrySet()) {
                properties.addProperty(entry.getKey()).setValue(entry.getValue());
            }
        }

        // Load the section type to determine inputs
        SectionType sectionType = sectionSourceContext.loadSectionType(functionName, sectionSourceClassName, location, properties);

        // Determine the input to use
        SectionInputType[] inputTypes = sectionType.getSectionInputTypes();
        SectionInputType inputType;
        String inputName = functionConfiguration.getInput();
        if (inputName != null) {
            // Never use an input other than the one configured
            final String finalInputName = inputName;
            inputType = Arrays.stream(inputTypes)
                    .filter(it -> finalInputName.equals(it.getSectionInputName()))
                    .findFirst().orElse(null);
            if (inputType == null) {
                throw sectionDesigner.addIssue("Configured input '" + inputName + "' not found in " + functionName
                        + " (" + sectionSourceClassName + " has inputs: "
                        + Arrays.stream(inputTypes).map(SectionInputType::getSectionInputName).collect(Collectors.joining(", ")) + ")");
            }
        } else if (inputTypes.length == 1) {
            // Use the only input
            inputType = inputTypes[0];
            inputName = inputType.getSectionInputName();
        } else {
            throw sectionDesigner.addIssue("Require configuring input for " + functionName
                    + " (" + sectionSourceClassName + ") as it contains multiple inputs ("
                    + Arrays.stream(inputTypes).map(SectionInputType::getSectionInputName).collect(Collectors.joining(", ")) + ")");
        }

        // Create the subsection
        SubSection subSection = sectionDesigner.addSubSection(functionName, sectionSourceClassName, location);
        properties.configureProperties(subSection);

        // Load the object dependencies
        for (SectionObjectType objectType : sectionType.getSectionObjectTypes()) {
            String objectTypeName = objectType.getObjectType();
            String typeQualifier = objectType.getTypeQualifier();
            String objectName = ((typeQualifier != null) ? typeQualifier + "_" : "") + objectTypeName;
            SectionObject externalObject = externalObjects.computeIfAbsent(objectName, (key) -> {
                SectionObject object = sectionDesigner.addSectionObject(objectName, objectTypeName);
                if (typeQualifier != null) {
                    object.setTypeQualifier(typeQualifier);
                }
                return object;
            });
            sectionDesigner.link(subSection.getSubSectionObject(objectType.getSectionObjectName()), externalObject);
        }

        return new SectionSourceComposedFunction(functionConfiguration, sectionType, inputName, inputType, subSection, sectionDesigner);
    }

    /**
     * Composed function for the {@link SectionSource}.
     */
    private static class SectionSourceComposedFunction implements ComposedFunction {

        private final FunctionConfiguration functionConfiguration;

        private final String inputName;

        private final SectionInputType inputType;

        private final SubSection subSection;

        private final ComposedFunctionOutput[] outputs;

        private final ComposedFunctionOutput[] escalations;

        private final SectionDesigner sectionDesigner;

        public SectionSourceComposedFunction(FunctionConfiguration functionConfiguration, SectionType sectionType,
                                             String inputName, SectionInputType inputType, SubSection subSection,
                                             SectionDesigner sectionDesigner) {
            this.functionConfiguration = functionConfiguration;
            this.inputName = inputName;
            this.inputType = inputType;
            this.subSection = subSection;
            this.sectionDesigner = sectionDesigner;
            this.outputs = Arrays.stream(sectionType.getSectionOutputTypes())
                    .filter(outputType -> !outputType.isEscalationOnly())
                    .map(outputType -> new ComposedFunctionOutput(outputType.getSectionOutputName(), outputType.getArgumentType()))
                    .toArray(ComposedFunctionOutput[]::new);
            this.escalations = Arrays.stream(sectionType.getSectionOutputTypes())
                    .filter(SectionOutputType::isEscalationOnly)
                    .map(outputType -> new ComposedFunctionOutput(outputType.getSectionOutputName(), outputType.getArgumentType()))
                    .toArray(ComposedFunctionOutput[]::new);
        }

        /*
         * ================ ComposeFunction ===================
         */

        @Override
        public FunctionConfiguration getConfiguration() {
            return this.functionConfiguration;
        }

        @Override
        public SubSectionInput getInput() {
            return this.subSection.getSubSectionInput(this.inputName);
        }

        @Override
        public String getParameterType() {
            return this.inputType.getParameterType();
        }

        @Override
        public SubSectionOutput getNextOutput() {
            throw this.sectionDesigner.addIssue("Can not configure next for " + SectionSource.class.getSimpleName());
        }

        @Override
        public ComposedFunctionOutput[] getOutputs() {
            return this.outputs;
        }

        @Override
        public ComposedFunctionOutput[] getEscalations() {
            return this.escalations;
        }

        @Override
        public SubSectionOutput getOutput(String outputName) {
            return this.subSection.getSubSectionOutput(outputName);
        }
    }


}
