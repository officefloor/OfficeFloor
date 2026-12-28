 [![Website](https://img.shields.io/website-up-down-green-red/https/framework.officefloor.net.svg?label=https://framework.officefloor.net)](https://framework.officefloor.net)

 ![Continuous Integration](https://github.com/officefloor/OfficeFloor/workflows/Continuous%20Integration/badge.svg)
 [![codecov](https://codecov.io/gh/officefloor/OfficeFloor/branch/master/graph/badge.svg)](https://codecov.io/gh/officefloor/OfficeFloor)

 [![Maven Central](https://img.shields.io/maven-central/v/net.officefloor/officefloor.svg)](https://search.maven.org/search?q=a:officefloor)
 ![GitHub](https://img.shields.io/github/license/officefloor/OfficeFloor)

# OfficeFloor

**Let AI add feature after feature, and your code stays tidy. Explicit Function Injection for Java REST.**

OfficeFloor is a Java framework built on Inversion of Coupling Control. Here is the problem it
solves. Let an AI keep adding features to a normal codebase and it slowly erodes into a tangle.
OfficeFloor stops that. Each endpoint is one YAML file that lists its steps in order. Each step is
one small Java class. Adding a feature means adding a step. The AI gets one obvious place to put
new code, and the rest stays put.

More information and tutorials at [https://framework.officefloor.net](https://framework.officefloor.net)


## Explicit Function Injection your AI cannot erode

The file name encodes the HTTP method and URL path. The file body declares each function step, its
class, and how outputs connect to the next step:

```yaml
# File: src/main/resources/officefloor/rest/greeting.POST.yml
# Mapped to: POST /greeting

validate:
  class: ValidateGreetingLogic
  outputs:
    valid: build

build:
  class: PostGreetingLogic
  next: audit

audit:
  class: AuditGreetingLogic
```

Each function class does one job. It declares only the objects it needs, and OfficeFloor injects
them. No function knows about the others. The YAML file lists every step, the order they run in,
and where each one branches. That is the whole endpoint, in one file.

This is what keeps your application tidy as it grows. To add a feature you add a step. That means
one small new class and one new line in the file. Everything already there stays exactly as it
was. There is only one place each piece of logic can go, so an AI cannot scatter it around.

Because the whole structure sits in the files, OfficeFloor needs no extra AI tooling. There is no
Model Context Protocol (MCP) server or plugin to work out how your endpoints connect. The YAML
already says so.


## Getting started

Import the OfficeFloor BOM and add WoOF (Web on OfficeFloor):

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
</dependencies>
```

Then add a YAML file under `src/main/resources/officefloor/rest/` and the class it names. The
[getting started guide](docs/getting-started.md) goes from zero to a running, tested endpoint.


## Inversion of Coupling Control

The paradigm behind OfficeFloor separates three concerns that most frameworks conflate:

* **Continuation Injection**: injecting functions to orchestrate application behaviour. This is
  what the YAML files express.
* **Dependency Injection**: injecting objects for state into functions, such as a `DataSource` or
  `EntityManager`.
* **Thread Injection**: injecting the thread (pool) to execute a particular function. Java 21 and 25
  virtual threads now cover the common case, so this is mostly a tuning option.

Read more in the paper [OfficeFloor: using office patterns to improve software design](http://doi.acm.org/10.1145/2739011.2739013)
or the [introductory blog post](https://sagenschneider.blogspot.com/2019/02/inversion-of-coupling-control.html).


## Why

AI is taking over much of the work junior developers once learned on, so fewer of them get the
chance to gain experience. AI also brings down what custom software costs to build.
[OfficeAssistant](https://github.com/officefloor/OfficeAssistant), built on OfficeFloor, aims to
make custom software affordable for small businesses, a market that could rarely pay for it
before. A bigger market means more work where junior developers can help small businesses with
their IT, and gain experience doing it.


## What is in this repository

* **Core**: the OfficeFloor compiler and runtime, managed functions, objects, teams and governance.
* **Web**: WoOF, REST YAML endpoints, JSON, security (including JWT), OpenAPI, templates and
  Thymeleaf.
* **Server**: the default OfficeFloor HTTP server, the servlet bridge and test utilities.
* **Persistence**: JDBC, H2, JPA with Hibernate, and Flyway migrations.
* **Activity and procedures**: modular composition of flows, and procedures in other JVM
  languages: Kotlin, Scala (with Cats Effect and ZIO) and JavaScript.
* **Maven plugin** and **Docker test** support.


## Related repositories

* **[OfficeSpring](https://github.com/officefloor/OfficeSpring)** ([website](https://spring.officefloor.net)):
  the OfficeFloor REST Spring Boot starters, Spring beans within OfficeFloor, and JEE (servlet,
  WAR, JAX-RS) integration. Start here if you use Spring Boot.
* **[OfficeExtras](https://github.com/officefloor/OfficeExtras)**: further modules that change
  rarely, such as other HTTP servers (Netty, Undertow, Vert.x), AWS SAM and Google Cloud Functions,
  NoSQL datastores, other JPA providers, R2DBC and caching.


## Documentation

- [Getting started](docs/getting-started.md): one dependency, one YAML file and one class, from
  zero to a running, tested endpoint.
- [YAML endpoint configuration](docs/yaml-endpoint-configuration.md): full reference for the
  endpoint file (naming, steps, `next:`/`outputs:`, escalations, governance, HTTPS).
- [Tutorials](docs/tutorials.md): categorised, runnable examples. The full narrated series is at
  [framework.officefloor.net/tutorials](https://framework.officefloor.net/tutorials/index.html).
