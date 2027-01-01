## OfficeFloor REST endpoints

Applies when adding or changing REST endpoints. This project serves REST through
OfficeFloor Function Injection on WoOF (Web on OfficeFloor): each endpoint is a
pipeline of small function classes wired together in YAML. There are no controllers.

- Requires `net.officefloor.web:woof` in the build, with the `net.officefloor:bom`
  imported for versions. The application starts from `net.officefloor.OfficeFloorMain`.
- Define each endpoint as a YAML file under `src/main/resources/officefloor/rest/`,
  named `<path>.<METHOD>.yml` (e.g. `owners/{ownerId}.PUT.yml` → `PUT /owners/{ownerId}`).
- One small function class per step; compose steps with `next:` and `outputs:`.
- Do NOT add Spring MVC, JAX-RS or servlet controllers, or a `main` class.
- Transactions: `govern: [ transaction ]` on steps, with `officefloor/govern/transaction.yml`.
- Errors: a handler YAML in `officefloor/escalation/`, not try/catch in each step.
- Spring Boot project? These rules do not apply: use the OfficeSpring rules at
  https://spring.officefloor.net/AGENTS.md.

### Worked example — `PUT /owners/{ownerId}`

The whole shape of an endpoint. The sections after this one are the reference.

`src/main/resources/officefloor/rest/owners/{ownerId}.PUT.yml`

```yaml
# First step runs first. Validate before Load so an invalid body is a 400,
# not masked by a 404 for a missing owner.
validate:
  class: com.example.owner.ValidateOwner
  next: load
load:
  class: com.example.owner.LoadOwner
  govern: [ transaction ]
  next: apply
apply:
  class: com.example.owner.ApplyOwner
  govern: [ transaction ]
  next: save
save:
  class: com.example.owner.SaveOwner
  govern: [ transaction ]
  next: respond
respond:
  class: com.example.owner.RespondWithOwner
  govern: [ transaction ]
```

`src/main/resources/officefloor/govern/transaction.yml`

```yaml
governance:
  source: net.officefloor.jpa.JpaTransactionGovernanceSource
```

```java
@HttpObject // parsed from the JSON request body, once per request
public record OwnerRequest(String firstName, String lastName) {}

// One public method each. State moves by Out<T> (set) → @Val (read), matched by type.
public class ValidateOwner {
  public void validate(OwnerRequest request) throws InvalidOwnerException {
    if (request.lastName() == null || request.lastName().isBlank())
      throw new InvalidOwnerException("lastName is required"); // handled below
  }
}
public class LoadOwner {
  public void load(@HttpPathParameter("ownerId") String ownerId, OwnerRepository repository,
      Out<Owner> ownerOut) throws OwnerNotFoundException {
    int id = Integer.parseInt(ownerId); // path, query and header values arrive as String
    Owner owner = repository.findById(id);
    if (owner == null) throw new OwnerNotFoundException(id);
    ownerOut.set(owner);
  }
}
public class ApplyOwner { // @Val yields the stored object, not a copy — mutate in place
  public void apply(OwnerRequest request, @Val Owner owner) {
    owner.setFirstName(request.firstName());
    owner.setLastName(request.lastName());
  }
}
public class SaveOwner {
  public void save(@Val Owner owner, OwnerRepository repository) {
    repository.save(owner);
  }
}
public class RespondWithOwner {
  public void respond(@Val Owner owner, ObjectResponse<OwnerResponse> response) {
    response.send(OwnerResponse.from(owner)); // this step responds; 200 by default
  }
}
```

`src/main/resources/officefloor/objects/OwnerRepository.yml` (state injected by type)

```yaml
managed-object:
  class: com.example.owner.OwnerRepository
```

```java
public class OwnerRepository {
  private @Dependency EntityManager entityManager; // net.officefloor.plugin.clazz.Dependency

  public Owner findById(int id) { return entityManager.find(Owner.class, id); }
  public void save(Owner owner) { entityManager.persist(owner); }
}
```

`src/main/resources/officefloor/escalation/com.example.owner.OwnerNotFoundException.yml`

```yaml
handle:
  class: com.example.owner.HandleOwnerNotFound
```

```java
public class HandleOwnerNotFound {
  public void handle(@Parameter OwnerNotFoundException ex,
      @HttpResponse(status = 404) ObjectResponse<Problem> response) {
    response.send(new Problem(ex.getMessage()));
  }
}
```

### Step wiring

Each top-level YAML entry is a developer-chosen step name; the first is the entry
point. `class:` names the function. **Give each function class exactly one public
method** — several public methods fail at start-up unless every reference adds
`method:`.

- `next: <step>` — run that step afterwards. This step's return value arrives there
  as `@Parameter T`.
- `outputs: { <name>: <step> }` — conditional branches. Declare a
  `@FunctionalInterface` parameter annotated `@Flow("<name>")`
  (`net.officefloor.plugin.section.clazz.Flow`) and call it to take the branch; its
  argument arrives in the target step as `@Parameter`. Not calling it short-circuits.

### Function parameters

Declare only what the step needs; they resolve by role:

- `@HttpPathParameter("name")`, `@HttpQueryParameter("name")`,
  `@HttpHeaderParameter("name")` (`net.officefloor.web`) — always `String`; parse it
  yourself. Declaring `int` fails at start-up.
- The request body — annotate the request DTO class with `@HttpObject` and declare it
  as a parameter. It is parsed once per request and **any** step may declare it. Never
  republish it with `Out<T>`: a variable of the same type fails at start-up
  ("already added").
- Managed objects — declared under `officefloor/objects/` (`managed-object:` with
  `class:` for a plain class, or `source:` for a managed object source such as a
  `DataSource` or JPA `EntityManager`); injected by type. A plain class gets its own
  dependencies through `@Dependency` fields.
- Two objects of the same type (such as two databases) — choose by
  `@Qualified("<file name>")`. Where there is no code to annotate, such as a
  `Connection`, configure it under `managed-object:` with
  `dependencies: { javax.sql.DataSource: { qualifier: <file name> } }`.
- `ObjectResponse<T>` (`net.officefloor.web.ObjectResponse`) — send the response as
  JSON with `response.send(dto)`. Annotate the parameter
  `@HttpResponse(status = 201)` (`net.officefloor.web.HttpResponse`) for another
  status. Setting the status on `ServerHttpConnection` does not work: `send` replaces it.
- `@Parameter T` (`net.officefloor.plugin.section.clazz.Parameter`) — the previous
  step's return value, a `@Flow` argument, or a thrown escalation.
- In a Java class section (`addSection(Class)` in tests or Java configuration, not a
  YAML step), a method with an exception `@Parameter` handles that exception for the
  class's other methods. Never pass an exception between methods as `@Parameter`: wrap
  it, or the handler and the method that rethrows it loop until out of memory.

### Passing state between steps — `Out<T>` / `@Val`

Steps do not call each other. Beyond the single `@Parameter` hand-off, publish state
into a variable (`net.officefloor.plugin.variable`):

- Producer declares `Out<T>` and calls `set(...)`; consumer declares `@Val T`.
- Matching is **by type**.
- `@Val` yields the same object the producer stored, **not a copy** — so an `Apply`
  step mutates the entity in place and later steps see the change.

### Naming

Verb plus entity: `Load<E>` (fetch by path parameter, publishes `Out<E>`, throws when
absent) · `Build<E>` (construct from body) · `Validate<E>` (check the body) ·
`Apply<E>` (mutate) · `Save<E>` · `Delete<E>` · `RespondWith<E>` (200) ·
`RespondWith<E>Created` (`@HttpResponse(status = 201)`) · `RespondWithNoContent`.

Keep DTOs at the edges — request body in at the first step, response DTO out at the
responder. Steps in between work with entities.

### Validation and transactions

- There is no `@Valid`: a `Validate<E>` step checks the body and throws a checked
  exception, routed to a handler that responds 400. Put it first, so an invalid body
  is a 400 rather than a 404 from a later `Load`.
- Transactions over the JPA `EntityManager` (`officejpa`) are governance: list
  `govern: [ transaction ]` on **every** step that reads or writes entities, with
  `officefloor/govern/transaction.yml` naming `JpaTransactionGovernanceSource`. The
  transaction commits when the flow leaves the governed steps, and rolls back when an
  exception escapes them (a handled 4xx or an unhandled 500 alike). So do **not** list
  the governance on an escalation handler, unless the changes made before the
  exception are to be kept: a handler listing it continues the transaction, and
  commits them. Do not call
  `getTransaction()` on the injected `EntityManager`: OfficeFloor manages it.
- For a plain JDBC `Connection` (`officejdbc`), do the same with
  `net.officefloor.jdbc.JdbcTransactionGovernanceSource`, and do not call `commit()`
  or `rollback()` on the injected `Connection`.
- Without `govern: [ transaction ]` the `EntityManager` or `Connection` still commits
  at the end of the request, **even when an error response is sent** — so never leave
  a step that changes data ungoverned.

### Errors

Functions throw; handlers respond. The exception must be **checked** (`extends
Exception`) so it appears in the `throws` clause. Put the handler in
`officefloor/escalation/<fully.qualified.ExceptionClass>.yml`, taking the exception as
`@Parameter` and responding via `@HttpResponse(status = …) ObjectResponse<T>`. For a
handler or step that only needs a status, throw
`new HttpException(HttpStatus.FORBIDDEN, null, "message")`
(`net.officefloor.server.http`; the third argument is the response body). Anything
unhandled is logged and sent as a 500 with `{"error":"Internal Server Error"}`: the
exception's message is **not** sent, so add a handler if the client needs it.

### Security

Require HTTPS for a whole endpoint file, or for a path and everything below it with a
`<path>.yml` file (no method in the name):

```yaml
composition:
  secure: true
```

Authentication is configured under `officefloor/security/`; follow the security
tutorials rather than writing filters. Restrict an endpoint to roles (in a `<path>.yml`
file, `security:` is at the top level, and covers everything below the path):

```yaml
composition:
  security:
    Basic:                      # file name in officefloor/security/
      any-role: [ manager ]     # 401 if not logged in, 403 without the role
```

A function with an `HttpAccessControl` parameter requires a logged in user.

### Testing

Test endpoints in memory with `MockWoofServerExtension` (`net.officefloor.web:woof_test`):
`server.send(MockHttpServer.mockRequest("/owners/1"))` then
`.assertJson(200, expected)`. Function classes are plain objects, so unit test them
directly too.

### Worked examples

Each is a complete, tested application. Before building one of these for the first time,
read its `src/main` and follow it. All are under
`https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/`:

- `persistence/CrudHttpServer` — Create, read, update and delete with JPA, using small functions again across the endpoints.
- `persistence/TransactionHttpServer` — Commit or undo the changes of the functions of an endpoint.
- `core/ErrorResponseHttpServer` — Send every error in one consistent format, and choose which handler is used.
- `core/BranchHttpServer` — Choose which function is next with the outputs of a function.
- `core/GovernanceHttpServer` — Write your own governance, such as auditing, and place it around functions.
- `persistence/QualifierHttpServer` — Choose between dependencies of the same type, such as two databases.
- `infrastructure/SupplierHttpServer` — Provide the objects of another library for dependency injection.
- `infrastructure/AsynchronousHttpServer` — Call another service without holding a thread while waiting.
- `infrastructure/CorsHttpServer` — Intercept every request to allow web pages from other sites.
- `infrastructure/HealthHttpServer` — Provide health checks for the likes of Kubernetes and load balancers.
- `core/ApplicationHttpServer` — Bring CRUD, validation, errors, transactions, security, OpenAPI and tests together.
- `core/InputHttpServer` — Obtain query parameters, headers, cookies and forms, including optional and invalid values.
- `core/StateHttpServer` — Keep objects for one request, the session of a user, or the whole application.
- `security/RoleHttpServer` — Restrict endpoints to users with a role.
- `infrastructure/BackgroundHttpServer` — Run work regularly without a request, such as deleting expired data.
- `core/SwaggerHttpServer` — Document the endpoints, including error responses and security.

- Full reference: https://framework.officefloor.net/llms.txt
