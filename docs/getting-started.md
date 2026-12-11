# Getting Started with OfficeFloor

This gets you from zero to a running REST endpoint on OfficeFloor: one dependency, one YAML file
and one plain Java class. There is no `main` class to write and no controller annotations.

Using Spring Boot? Start with [OfficeSpring](https://spring.officefloor.net) instead. It adds the
same YAML endpoints to an existing Spring Boot application.

## 1. Add the Maven dependencies

OfficeFloor is published to Maven Central. Import the OfficeFloor BOM so that all OfficeFloor
modules line up on one version, then add WoOF (Web on OfficeFloor):

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>net.officefloor</groupId>
      <artifactId>bom</artifactId>
      <version>4.1.0</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency>
    <groupId>net.officefloor.web</groupId>
    <artifactId>woof</artifactId>
  </dependency>

  <!-- Testing -->
  <dependency>
    <groupId>net.officefloor.web</groupId>
    <artifactId>woof_test</artifactId>
    <scope>test</scope>
  </dependency>
  <dependency>
    <groupId>org.junit.jupiter</groupId>
    <artifactId>junit-jupiter</artifactId>
    <scope>test</scope>
  </dependency>
</dependencies>
```

## 2. Your first endpoint

An endpoint is a YAML file under `src/main/resources/officefloor/rest/`. The file name encodes the
URL path and the HTTP method as `{path}.{METHOD}.yml`. Directories nest the path, and `{curly}`
names become path parameters:

```text
officefloor/rest/
└── greeting/
    └── {name}.GET.yml     →  GET  /greeting/{name}
```

The YAML file names the Java class that handles the request:

```yaml
# src/main/resources/officefloor/rest/greeting/{name}.GET.yml
service:
  class: com.example.GreetingLogic
```

`service` is the step's name. You choose it. The first step in the file is the one invoked when the
request arrives.

## 3. The handler class

The handler is a plain Java class. Its single public method is used automatically. If the class
has more than one public method, name the one to call with `method:` in the YAML.

```java
package com.example;

import net.officefloor.web.HttpPathParameter;
import net.officefloor.web.ObjectResponse;

public class GreetingLogic {

    public void service(@HttpPathParameter("name") String name, ObjectResponse<Greeting> response) {
        response.send(new Greeting("Hello " + name));
    }
}
```

```java
package com.example;

public record Greeting(String message) {
}
```

Each parameter is injected:

- `@HttpPathParameter("name")` takes the `{name}` segment of the URL.
- `ObjectResponse<Greeting>` sends the object back as JSON.

Other annotations in the `net.officefloor.web` package take query parameters, headers, cookies
and the request body (`@HttpObject`).

## 4. Test it

`MockWoofServerExtension` starts the application in memory, so the endpoint is tested without
opening a port:

```java
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.server.http.mock.MockHttpServer;
import net.officefloor.woof.mock.MockWoofServerExtension;

public class GreetingTest {

    @RegisterExtension
    public final MockWoofServerExtension server = new MockWoofServerExtension();

    @Test
    public void greeting() {
        this.server.send(MockHttpServer.mockRequest("/greeting/Daniel"))
                .assertJson(200, new Greeting("Hello Daniel"));
    }
}
```

Because `GreetingLogic` is a plain object, you can also unit test it directly.

## 5. Run it

OfficeFloor applications start from `net.officefloor.OfficeFloorMain`. Package the application
as an executable jar with the Maven Shade plugin:

```xml
<build>
  <plugins>
    <plugin>
      <groupId>org.apache.maven.plugins</groupId>
      <artifactId>maven-shade-plugin</artifactId>
      <version>3.6.0</version>
      <executions>
        <execution>
          <phase>package</phase>
          <goals>
            <goal>shade</goal>
          </goals>
          <configuration>
            <transformers>
              <transformer implementation="org.apache.maven.plugins.shade.resource.ManifestResourceTransformer">
                <mainClass>net.officefloor.OfficeFloorMain</mainClass>
              </transformer>
              <transformer implementation="org.apache.maven.plugins.shade.resource.ServicesResourceTransformer" />
            </transformers>
          </configuration>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

Then build and run it:

```bash
mvn package
java -jar target/greeting-1.0.0.jar
```

```bash
curl http://localhost:7878/greeting/Daniel
# {"message":"Hello Daniel"}
```

The HTTP port defaults to 7878 and HTTPS to 7979. Change them with `-Dhttp.port=8080` and
`-Dhttps.port=8443`.

## Next steps

- [YAML endpoint configuration](yaml-endpoint-configuration.md): the full endpoint model, with
  multi-step flows, branches, escalations and governance.
- [Tutorials](tutorials.md): runnable examples covering dependency injection, persistence,
  security, thread injection, testing and deployment.
