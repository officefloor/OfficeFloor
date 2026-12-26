/*-
 * #%L
 * Team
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

package net.officefloor.activity.team.build;

import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;
import io.github.classgraph.ClassGraph;
import io.github.classgraph.Resource;
import io.github.classgraph.ScanResult;
import net.officefloor.activity.team.TeamConfiguration;
import net.officefloor.activity.team.TypeQualificationConfiguration;
import net.officefloor.compile.properties.PropertyList;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeTeam;
import net.officefloor.compile.spi.office.source.OfficeSourceContext;
import net.officefloor.compile.spi.officefloor.DeployedOffice;
import net.officefloor.compile.spi.officefloor.OfficeFloorDeployer;
import net.officefloor.compile.spi.officefloor.OfficeFloorTeam;
import net.officefloor.compile.spi.officefloor.source.OfficeFloorSourceContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TeamEmployer {

    private static final ObjectMapper MAPPER = YAMLMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    /**
     * Employs the {@link TeamDeployer}.
     *
     * @param deployer {@link OfficeFloorDeployer}.
     * @param context  {@link OfficeFloorSourceContext}.
     * @param office   {@link DeployedOffice}. May be <code>null</code>.
     * @return {@link TeamDeployer}.
     */
    public static TeamDeployer employTeamDeployer(OfficeFloorDeployer deployer,
                                                  OfficeFloorSourceContext context,
                                                  DeployedOffice office) {
        return new TeamDeployer() {

            @Override
            public OfficeFloorTeam addTeam(String teamName, String teamLocation,
                                           PropertyList properties) throws Exception {
                TeamConfiguration config = readConfiguration(teamName, teamLocation, properties, deployer, context);
                deployer.enableAutoWireTeams();
                return createTeam(teamName, config, deployer);
            }

            @Override
            public Map<String, OfficeFloorTeam> addTeams(String teamsDirectory,
                                                         PropertyList properties) throws Exception {
                Map<String, OfficeFloorTeam> teams = new HashMap<>();

                String dir = teamsDirectory;
                while (dir.endsWith("/")) {
                    dir = dir.substring(0, dir.length() - 1);
                }
                dir = dir + "/";

                try (ScanResult result = new ClassGraph().acceptPaths(dir).scan()) {
                    for (String yamlExtension : new String[]{"yml", "yaml"}) {
                        for (Resource resource : result.getResourcesWithExtension(yamlExtension)) {
                            String path = resource.getPath();
                            String teamName = path.substring(dir.length(),
                                    path.length() - ".".length() - yamlExtension.length());
                            TeamConfiguration config = readConfiguration(teamName, path, properties, deployer, context);
                            teams.put(teamName, createTeam(teamName, config, deployer));
                        }
                    }
                }

                if (!teams.isEmpty()) {
                    deployer.enableAutoWireTeams();
                }

                return teams;
            }
        };
    }

    /**
     * Enables auto-wiring of {@link OfficeFloorTeam} instances to managed functions at the
     * {@link OfficeArchitect} level, but only when at least one team YAML file is present
     * in the given classpath directory.  Callers must separately load the teams at the
     * {@link OfficeFloorDeployer} level via {@link #employTeamDeployer}.
     *
     * @param teamsDirectory Classpath directory to scan for team YAML files.
     * @param officeArchitect {@link OfficeArchitect} to enable auto-wire on when teams exist.
     * @throws Exception If the classpath scan fails.
     */
    public static void enableOfficeAutoWireTeams(String teamsDirectory,
                                                 OfficeArchitect officeArchitect) throws Exception {
        String dir = teamsDirectory;
        while (dir.endsWith("/")) {
            dir = dir.substring(0, dir.length() - 1);
        }
        dir = dir + "/";

        try (ScanResult result = new ClassGraph().acceptPaths(dir).scan()) {
            for (String ext : new String[]{"yml", "yaml"}) {
                if (!result.getResourcesWithExtension(ext).isEmpty()) {
                    officeArchitect.enableAutoWireTeams();
                    return;
                }
            }
        }
    }

    /**
     * Reads the {@link TeamConfiguration}.
     *
     * @param teamName     Name of the team.
     * @param teamLocation Location of the team configuration.
     * @param properties   {@link PropertyList}.
     * @param deployer     {@link OfficeFloorDeployer}.
     * @param context      {@link OfficeFloorSourceContext}.
     * @return {@link TeamConfiguration}.
     */
    private static TeamConfiguration readConfiguration(String teamName, String teamLocation, PropertyList properties,
                                                       OfficeFloorDeployer deployer, OfficeFloorSourceContext context) {
        TeamConfiguration config;
        try {
            config = MAPPER.readValue(context.getConfigurationItem(teamLocation, properties).getReader(),
                    TeamConfiguration.class);
        } catch (JacksonException ex) {
            throw deployer.addIssue("Failed to read configuration " + teamLocation + " for team " + teamName, ex);
        }
        if (config == null) {
            throw deployer.addIssue("No configuration in " + teamLocation + " for team " + teamName);
        }
        if ((config.getSource() == null) || (config.getSource().isBlank())) {
            throw deployer.addIssue("Must configure source for team " + teamName + " (" + teamLocation + ")");
        }
        return config;
    }

    private static OfficeFloorTeam createTeam(String teamName, TeamConfiguration config,
                                              OfficeFloorDeployer deployer) {
        OfficeFloorTeam team = deployer.addTeam(teamName, config.getSource());

        if (config.getTeamSize() > 0) {
            team.setTeamSize(config.getTeamSize());
        }

        // Convenience single-type shorthand
        String type = config.getType();
        if (type != null && !type.isBlank()) {
            team.addTypeQualification(null, type);
        }

        // Multiple type qualifications
        List<TypeQualificationConfiguration> qualifications = config.getTypeQualifications();
        if (qualifications != null) {
            for (TypeQualificationConfiguration tq : qualifications) {
                team.addTypeQualification(tq.getQualifier(), tq.getType());
            }
        }

        Map<String, String> props = config.getProperties();
        if (props != null) {
            props.forEach(team::addProperty);
        }

        return team;
    }

}
