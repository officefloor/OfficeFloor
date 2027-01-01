/*-
 * #%L
 * Managed Object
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

package net.officefloor.activity.managedobject.build;

import net.officefloor.activity.compose.build.ComposeArchitect;
import net.officefloor.activity.compose.build.ComposeContext;
import net.officefloor.activity.compose.build.ComposeLinkHandler;
import net.officefloor.activity.compose.build.ComposeSource;
import net.officefloor.activity.managedobject.ManagedObjectConfiguration;
import net.officefloor.activity.managedobject.ManagedObjectDependencyConfiguration;
import net.officefloor.activity.managedobject.ManagedObjectSourceConfiguration;
import net.officefloor.compile.impl.util.CompileUtil;
import net.officefloor.compile.managedobject.ManagedObjectDependencyType;
import net.officefloor.compile.managedobject.ManagedObjectFlowType;
import net.officefloor.compile.managedobject.ManagedObjectFunctionDependencyType;
import net.officefloor.compile.managedobject.ManagedObjectType;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeManagedObject;
import net.officefloor.compile.spi.office.OfficeManagedObjectDependency;
import net.officefloor.compile.spi.office.OfficeManagedObjectFlow;
import net.officefloor.compile.spi.office.OfficeManagedObjectSource;
import net.officefloor.compile.spi.office.OfficeSectionInput;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.frame.api.managedobject.ManagedObject;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.plugin.managedobject.clazz.ClassManagedObjectSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Employs {@link ManagedObjectArchitect} instances. */
public class ManagedObjectEmployer {

    /**
     * Employs the {@link ManagedObjectArchitect}.
     *
     * @param officeArchitect  {@link OfficeArchitect}.
     * @param composeArchitect {@link ComposeArchitect}.
     * @param context          {@link OfficeSourceContext}.
     * @return {@link ManagedObjectArchitect}.
     */
    public static ManagedObjectArchitect employManagedObjectArchitect(OfficeArchitect officeArchitect,
                                                                      ComposeArchitect composeArchitect,
                                                                      OfficeSourceContext context) {
        return new ManagedObjectArchitect() {

            @Override
            public OfficeManagedObject addManagedObject(String managedObjectName, String managedObjectLocation, PropertyList properties) throws Exception {
                return composeArchitect.addComposition(managedObjectName, new ManagedObjectComposeSource(), managedObjectLocation, properties, ManagedObjectConfiguration.class);
            }

            @Override
            public Map<String, OfficeManagedObject> addManagedObjects(String managedObjectDirectory, PropertyList properties) throws Exception {
                Map<String, OfficeManagedObject> managedObjects = new HashMap<>();
                composeArchitect.addCompositions(ManagedObject.class.getSimpleName(), (composeContext, listener) -> {
                    listener.composition(composeContext.getItemName(),
                            composeContext.addComposition(composeContext.getItemName(), new ManagedObjectComposeSource(), ManagedObjectConfiguration.class));
                }, managedObjectDirectory, properties, managedObjects::put);
                return managedObjects;
            }
        };
    }

    /** {@link ComposeSource} for managed objects. */
    protected static class ManagedObjectComposeSource implements ComposeSource<OfficeManagedObject, ManagedObjectConfiguration> {

        @Override
        public OfficeManagedObject source(ComposeContext<ManagedObjectConfiguration> context) throws Exception {
            OfficeArchitect officeArchitect = context.getOfficeArchitect();
            OfficeSourceContext officeContext = context.getOfficeSourceContext();

            // Obtain the name of the managed object
            String managedObjectName = context.getItemName();

            // Configure the managed object
            OfficeManagedObjectSource managedObjectSource;
            ManagedObjectType<?> managedObjectType;
            ManagedObjectConfiguration moConfiguration = context.getConfiguration();

            ManagedObjectSourceConfiguration configuration = moConfiguration.getManagedObject();

            if (configuration == null) {
                throw officeArchitect.addIssue("Must configure managed-object for " + managedObjectName);
            }

            // Determine if class
            String className = configuration.getClassName();
            if (className != null) {

                // Load the class based managed object
                managedObjectSource = officeArchitect.addOfficeManagedObjectSource(managedObjectName, ClassManagedObjectSource.class.getName());
                managedObjectSource.addProperty(ClassManagedObjectSource.CLASS_NAME_PROPERTY_NAME, className);

                // Load governance type
                PropertyList propertyList = officeContext.createPropertyList();
                propertyList.addProperty(ClassManagedObjectSource.CLASS_NAME_PROPERTY_NAME).setValue(className);

                // Provide the properties (never dropping the properties configured)
                Map<String, String> properties = configuration.getProperties();
                if (properties != null) {
                    properties.forEach((name, value) -> {
                        managedObjectSource.addProperty(name, value);
                        propertyList.addProperty(name).setValue(value);
                    });
                }
                managedObjectType = officeContext.loadManagedObjectType(managedObjectName, ClassManagedObjectSource.class.getName(), propertyList);

            } else {

                // Load the source based managed object
                String source = configuration.getSource();
                if (source == null) {
                    throw officeArchitect.addIssue("Must configure class or source for managed-object " + managedObjectName);
                }
                managedObjectSource = officeArchitect.addOfficeManagedObjectSource(managedObjectName, source);
                Map<String, String> properties = configuration.getProperties();
                PropertyList propertyList = officeContext.createPropertyList();
                if (properties != null) {
                    properties.forEach((name, value) -> {
                        managedObjectSource.addProperty(name, value);
                        propertyList.addProperty(name).setValue(value);
                    });
                }

                // Load the managed object type
                managedObjectType = officeContext.loadManagedObjectType(managedObjectName, source, propertyList);
            }

            // Handle start-after ordering
            List<String> startAfterTypes = configuration.getStartAfter();
            if (startAfterTypes != null) {
                for (String type : startAfterTypes) {
                    officeArchitect.startAfter(managedObjectSource, type);
                }
            }

            // Load the composition handling
            context.linkFlows(configuration.getOutputs(), managedObjectType.getFlowTypes(), new ComposeLinkHandler<ManagedObjectFlowType<?>>() {
                @Override
                public String getFlowName(ManagedObjectFlowType<?> flowType) {
                    return flowType.getFlowName();
                }

                @Override
                public void link(ManagedObjectFlowType<?> flowType, OfficeSectionInput handler) {
                    OfficeManagedObjectFlow flow = managedObjectSource.getOfficeManagedObjectFlow(flowType.getFlowName());
                    officeArchitect.link(flow, handler);
                }

                @Override
                public void handleNonConfiguredFlow(ManagedObjectFlowType<?> flowType) {
                    officeArchitect.addIssue("Must configure handler for " + ManagedObject.class.getSimpleName() + " output " + flowType.getFlowName());
                }

                @Override
                public void handleExtraConfiguredFlow(String flowName, String handlerName) {
                    officeArchitect.addIssue(ManagedObject.class.getSimpleName() + " does not define flow " + flowName);
                }
            });

            // Determine the scope (with default)
            ManagedObjectScope scope = configuration.getScope();
            if (scope == null) {
                scope = ManagedObjectScope.THREAD;
            }

            // Add the managed object (with type qualification)
            OfficeManagedObject managedObject = managedObjectSource.addOfficeManagedObject(managedObjectName, scope);

            // Provide the type qualifications
            String objectType = managedObjectType.getObjectType().getName();
            String qualifier = configuration.getQualifier();
            managedObject.addTypeQualification(null, objectType);
            managedObject.addTypeQualification(qualifier != null ? qualifier : managedObjectName, objectType);

            // Configure the dependencies
            Map<String, ManagedObjectDependencyConfiguration> dependencies = configuration.getDependencies();
            if (dependencies != null) {
                for (Map.Entry<String, ManagedObjectDependencyConfiguration> entry : dependencies.entrySet()) {
                    this.qualifyDependency(managedObjectName, entry.getKey(), entry.getValue(), managedObjectType,
                            managedObjectSource, managedObject, officeArchitect);
                }
            }

            // Return the managed object
            return managedObject;
        }

        /**
         * Qualifies the dependencies of the type.
         */
        private void qualifyDependency(String managedObjectName, String dependencyTypeName,
                                       ManagedObjectDependencyConfiguration configuration, ManagedObjectType<?> managedObjectType,
                                       OfficeManagedObjectSource managedObjectSource, OfficeManagedObject managedObject,
                                       OfficeArchitect officeArchitect) {

            // Ensure have qualifier
            String qualifier = (configuration != null) ? configuration.getQualifier() : null;
            if (CompileUtil.isBlank(qualifier)) {
                officeArchitect.addIssue("Must configure qualifier for dependency " + dependencyTypeName
                        + " of managed-object " + managedObjectName);
                return;
            }

            // Qualify the dependencies of the type
            Set<String> availableTypes = new TreeSet<>();
            boolean isQualified = false;
            for (ManagedObjectDependencyType<?> dependencyType : managedObjectType.getDependencyTypes()) {
                String typeName = dependencyType.getDependencyType().getName();
                availableTypes.add(typeName);
                if (typeName.equals(dependencyTypeName)) {
                    String dependencyName = dependencyType.getDependencyName();
                    managedObject.getOfficeManagedObjectDependency(dependencyName).setOverrideQualifier(qualifier);
                    if (managedObjectType.isInput()) {
                        managedObjectSource.getInputOfficeManagedObjectDependency(dependencyName)
                                .setOverrideQualifier(qualifier);
                    }
                    isQualified = true;
                }
            }

            // Qualify also for the functions (such as used on start up)
            for (ManagedObjectFunctionDependencyType dependencyType : managedObjectType.getFunctionDependencyTypes()) {
                String typeName = dependencyType.getFunctionObjectType().getName();
                availableTypes.add(typeName);
                if (typeName.equals(dependencyTypeName)) {
                    managedObjectSource.getOfficeManagedObjectFunctionDependency(dependencyType.getFunctionObjectName())
                            .setOverrideQualifier(qualifier);
                    isQualified = true;
                }
            }

            // Ensure have the dependency (otherwise likely misspelled)
            if (!isQualified) {
                officeArchitect.addIssue("No dependency of type " + dependencyTypeName + " for managed-object "
                        + managedObjectName + " (has " + String.join(", ", availableTypes) + ")");
            }
        }
    }

}
