# OfficeFloor Tutorials

Each tutorial is a complete, runnable OfficeFloor application, built and tested as part of the
OfficeFloor continuous build.

The full series with narrated explanations is on the website:
[https://framework.officefloor.net/tutorials/index.html](https://framework.officefloor.net/tutorials/index.html).
Each entry below links to its runnable source on GitHub.

Using Spring Boot? See the [OfficeSpring tutorials](https://spring.officefloor.net/tutorials/index.html).

## Start here

* **[Getting Started](getting-started.md)**: one dependency, one YAML file and one class, from zero to a running endpoint.

## Core REST and Dependency Injection

* **[REST](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/RestHttpServer)**: Declare REST endpoints as YAML configuration; dependency inject request data and services.
* **[Request Inputs](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/InputHttpServer)**: Obtain query parameters, headers, cookies and forms, including optional and invalid values.
* **[Dependency Injection](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/DiPojoHttpServer)**: Dependency inject plain old Java objects (POJOs) into REST procedures.
* **[Environment](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/EnvironmentHttpServer)**: Configure application behaviour across environments using properties and profiles.
* **[Logging](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/LoggerHttpServer)**: Inject loggers that identify their location within the application.
* **[Variables](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/VariableHttpServer)**: Pass values downstream with variables, without the caller sending them directly.
* **[State](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/StateHttpServer)**: Keep objects for one request, the session of a user, or the whole application.
* **[OpenAPI / Swagger](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/SwaggerHttpServer)**: Generate OpenAPI documentation from OfficeFloor REST YAML endpoint declarations.
* **[Exception Handling](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/ExceptionHttpServer)**: Handle and map exceptions within OfficeFloor REST flows.
* **[Error Responses](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/ErrorResponseHttpServer)**: Send every error in one consistent format, and choose which handler is used.
* **[Branching](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/BranchHttpServer)**: Choose which function is next with the outputs of a function.
* **[Governance](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/GovernanceHttpServer)**: Write your own governance, such as auditing, and place it around functions.
* **[Complete Application](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/ApplicationHttpServer)**: Bring CRUD, validation, errors, transactions, security, OpenAPI and tests together.

## Persistence

* **[Database](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/DatabaseHttpServer)**: Dependency inject a customised managed object backed by a database connection pool.
* **[CRUD](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/CrudHttpServer)**: Create, read, update and delete with JPA, using small functions again across the endpoints.
* **[Transactions](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/TransactionHttpServer)**: Run the functions of an endpoint within a transaction, with exception handlers keeping or undoing the changes.
* **[Qualifiers](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/QualifierHttpServer)**: Choose between dependencies of the same type, such as two databases.
* **[Flyway](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/FlywayHttpServer)**: Run Flyway schema migrations on application start up.

## Security

* **[Authentication](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/AuthenticationHttpServer)**: Configure HTTP authentication across REST endpoints.
* **[Roles](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/RoleHttpServer)**: Restrict endpoints to users with a role.
* **[JWT](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/JwtHttpServer)**: Single-server application with combined JWT security and authority.
* **[JWT Authority](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/JwtAuthorityHttpServer)**: Dedicated JWT authority server issuing and renewing tokens.
* **[JWT Resource](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/JwtResourceHttpServer)**: JWT-secured resource server validating tokens issued by a separate authority.
* **[Session](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/SessionHttpServer)**: Store and retrieve state between requests using the HTTP session.
* **[Secure Page](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/SecurePageHttpServer)**: Require HTTPS for an entire page and its links.
* **[Secure Link](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/SecureLinkHttpServer)**: Require HTTPS for an individual link within a page.

## Infrastructure and Concurrency

* **[Thread Injection](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/TeamHttpServer)**: Assign specific thread teams to procedures to performance-tune the application.
* **[Thread Affinity](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/ThreadAffinityHttpServer)**: Bind procedures to CPU cores using the Executive for cache-friendly execution.
* **[Asynchronous](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/AsynchronousHttpServer)**: Call another service without holding a thread while waiting.
* **[Start-up Ordering](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/StartBeforeHttpServer)**: Declare ordered start-up dependencies between ManagedObjectSource instances.
* **[Suppliers](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/SupplierHttpServer)**: Provide the objects of another library for dependency injection.
* **[CORS](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/CorsHttpServer)**: Intercept every request to allow web pages from other sites.
* **[Health Checks](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/HealthHttpServer)**: Provide health checks for the likes of Kubernetes and load balancers.
* **[Background Work](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/BackgroundHttpServer)**: Run work regularly without a request, such as deleting expired data.
* **[Activity](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/ActivityHttpServer)**: Modularise REST YAML configuration into reusable Activity units.
* **[Testing](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/infrastructure/TestHttpServer)**: Unit, system, and integration test OfficeFloor REST applications.

## Static Content

* **[Static Content](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/core/StaticContentHttpServer)**: Serve SPA assets (HTML, CSS, JavaScript) from the `PUBLIC/` classpath directory alongside REST endpoints.

## Polyglot

* **[Scala](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/features/polyglot/ScalaHttpServer)**: Implement OfficeFloor procedure logic in Scala.
* **[Kotlin](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/features/polyglot/KotlinHttpServer)**: Implement OfficeFloor procedure logic in Kotlin.
* **[JavaScript](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/features/polyglot/JavaScriptHttpServer)**: Implement OfficeFloor procedure logic in JavaScript via GraalVM.
* **[Cats Effect](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/features/polyglot/CatsHttpServer)**: Integrate Cats Effect functional IO into OfficeFloor REST composition.
* **[ZIO](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/features/polyglot/ZioHttpServer)**: Integrate ZIO functional effects into OfficeFloor REST composition.

## Deployment

* **[Deploy](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/cloud/platforms/DeployHttpServer)**: Package and deploy an OfficeFloor application including Docker containerisation.
* **[Embed in HttpServlet Container](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/legacy/HttpServletHttpServer)**: Embed WoOF inside an existing HttpServlet container such as Tomcat or Jetty.
