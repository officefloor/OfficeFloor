# YAML Endpoint Configuration Reference

This is the complete model for declaring REST endpoints as OfficeFloor YAML files.
Every endpoint's structure is explicit in one file. Its functions, their order, and their
conditional branches are all declared there. To add a feature you add a step, one small class and
one line, so your endpoints stay tidy as AI coding tools change them.

## File location and naming — path and method from the file name

Endpoints are YAML files placed under `src/main/resources/officefloor/rest/`. The file name
encodes both the HTTP method and the URL path. The naming convention is `{path}.{METHOD}.yml`:

```text
officefloor/rest/
├── greeting.GET.yml             →  GET  /greeting
└── greeting/
    ├── {name}.GET.yml           →  GET  /greeting/{name}
    ├── entity/
    │   └── {name}.GET.yml       →  GET  /greeting/entity/{name}
    ├── formal/
    │   └── {name}.GET.yml       →  GET  /greeting/formal/{name}
    └── {style}/
        └── {name}.GET.yml       →  GET  /greeting/{style}/{name}
```

Rules:

* Directory structure below `officefloor/rest/` becomes the URL path — deeper URLs are produced by nesting files in sub-directories.
* Curly-brace segments such as `{name}` become URL path parameters.
  A path parameter matches within the one segment of the path (it does not match `/`),
  so `/greeting/{name}` does not serve `/greeting/a/b`.
* A parameter ending with `+`, such as `{path+}`, matches the rest of the path (including `/`).
  It may only be at the end of the path.
* The special filename `index.{METHOD}.yml` maps to the root path `/`.

On start-up OfficeFloor scans the classpath for these YAML files and registers each one as a
handler for its HTTP method and URL path. No additional Java or XML configuration is needed.

## Functions — entries are named, the first is the entry point

Inside each YAML file, top-level entries are named functions. The label on each entry is a
developer-chosen name used to wire functions together — **it is not a keyword.** A function identifies
the Java class that implements it:

```yaml
myLabel:
  class: com.example.MyLogic
```

The **first entry** in the file is always called when the HTTP request arrives.

When a class has only one public method, that method is used automatically.

## `method:` — required for multi-method classes

When a class has more than one public method, OfficeFloor cannot determine which to call and the
application fails to start with:

```text
Require configuring method for service (GreetingStyleLogic) as it contains
multiple public methods (casual, formal)
```

Every YAML entry that references such a class must include `method:` to name which method to
invoke:

```yaml
# greeting/formal/{name}.GET.yml
service:
  class: com.example.GreetingStyleLogic
  method: formal
```

```yaml
# greeting/casual/{name}.GET.yml
service:
  class: com.example.GreetingStyleLogic
  method: casual
```

Both entries reference the same class but each picks a different method.

## `next:` — an unconditional next function

Use `next:` to chain to the next function unconditionally after the current function completes:

```yaml
service:
  class: net.officefloor.tutorial.catshttpserver.ServiceLogic
  method: service
  next: send

send:
  class: net.officefloor.tutorial.catshttpserver.ServiceLogic
  method: send
```

### How data flows to a `next:` function in code

The value a handler method **returns** becomes the input to the `next:` function. The receiving
method declares a parameter annotated with `@Parameter` (from
`net.officefloor.plugin.section.clazz.Parameter`) to receive it. Returning a value plus `next:`
is the lightweight way to pass data downstream when there is no branching:

```java
// The function with `next: save` returns a PricedOrder ...
public class CalculatePricingLogic {
    public PricedOrder price(@Parameter OrderRequest order, PricingService pricingService) {
        double total = pricingService.calculateTotal(order.getProductId(), order.getQuantity());
        return new PricedOrder(order.getProductId(), order.getQuantity(), total);
    }
}

// ... and the `save` function receives it as an @Parameter
public class SaveOrderLogic {
    public void save(@Parameter PricedOrder order, OrderService orderService,
                     ObjectResponse<OrderResponse> response) {
        String orderId = orderService.createOrder(order.getProductId(), order.getQuantity(), order.getTotal());
        response.send(new OrderResponse(orderId, order.getProductId(), order.getQuantity(), order.getTotal()));
    }
}
```

Only the type matters for the wiring: the return type of one function is matched to the `@Parameter`
type of the next.

## `outputs:` — conditional branches

A function may declare named outputs. Each output maps a branch name to the function to run when the
handler triggers that output — enabling conditional flow:

```yaml
validate:
  class: com.example.ValidateOrderLogic
  outputs:
    valid: price

price:
  class: com.example.CalculatePricingLogic
  next: save

save:
  class: com.example.SaveOrderLogic
```

Here `validate` continues to `price` only via its `valid` output. `price` then always continues
to `save`. The whole flow, validate then price then save, is declared here without opening any
Java file.

### How an output is defined and triggered in code — `@Flow`

The output name in the YAML (`valid`) is not magic — it is matched to a **flow** declared in the
handler. A flow is a custom `@FunctionalInterface` parameter annotated with `@Flow` (from
`net.officefloor.plugin.section.clazz.Flow`), where the annotation value is the output name. The
handler *triggers* the branch by calling the interface's method; the argument passed becomes the
`@Parameter` of the receiving function:

```java
public class ValidateOrderLogic {

    // Custom functional interface = the "valid" branch. Its argument type (OrderRequest)
    // becomes the @Parameter of the target function (price).
    @FunctionalInterface
    public interface ValidOrderFlow {
        void flow(OrderRequest order);
    }

    public void service(
            OrderRequest request,                          // @HttpObject class, parsed from the request body
            @Flow("valid") ValidOrderFlow validFlow,       // maps to `outputs: { valid: price }`
            ObjectResponse<OrderResponse> response) {
        if (request.getProductId() == null || request.getProductId().isBlank()
                || request.getQuantity() <= 0) {
            // Invalid: respond directly and short-circuit — `price`/`save` never run.
            response.send(new OrderResponse(null, request.getProductId(), request.getQuantity(), 0.0));
        } else {
            // Valid: route to whatever function `valid` is mapped to in the YAML (here, price).
            validFlow.flow(request);
        }
    }
}
```

Key points:

* `@Flow("valid")` binds the parameter to the YAML output named `valid`; the class name of the functional interface (`ValidOrderFlow`) is arbitrary.
* Calling `validFlow.flow(request)` transfers execution to the mapped function. The argument (`request`) arrives there as an `@Parameter`.
* A function can declare several `@Flow` parameters for several outputs, and simply not call the ones whose branches should not run — that is how conditional and short-circuit routing is expressed.
* This keeps each class ignorant of the others: `ValidateOrderLogic` never names `CalculatePricingLogic`. The YAML `outputs:` map is the single place the wiring lives.

## `escalations:` — exception handling

Exceptions (called *escalations* in OfficeFloor) are handled with the **same function-injection
model** as `outputs:` and `next:`: a handler is a plain Java class whose method receives the
routed value as an `@Parameter` and writes the response with `ObjectResponse`. The one
difference is *how the branch is triggered* — a function does not call a `@Flow` method, it simply
**throws the exception**, and OfficeFloor routes it to the matching handler.

### The exception must be checked (`extends Exception`)

For OfficeFloor to discover and route an escalation, the exception must be a **checked**
exception so that it appears in the method's `throws` clause. That `throws` clause is how the
YAML wiring is validated at start-up:

```java
public class MockException extends Exception {
    public MockException(String message) {
        super(message);
    }
}
```

The service function just declares and throws it — it names no handler:

```java
public class MethodService {
    public void service() throws MockException {
        throw new MockException("thrown");
    }
}
```

### The handler receives the exception as `@Parameter`

The thrown exception is passed to the handler exactly like any other function input — via
`@Parameter` (from `net.officefloor.plugin.section.clazz.Parameter`). This is the same
annotation used to receive a `next:` return value or a `@Flow` argument; for an escalation the
value is the thrown exception object:

```java
public class MethodExceptionHandler {
    public void handle(@Parameter MockException ex, ObjectResponse<String> response) {
        response.send("Method handled: " + ex.getMessage());
    }
}
```

The handler sets a different HTTP status by throwing an `HttpException` with that status.

### Three levels of routing (highest precedence first)

The Java classes are written identically regardless of which level catches the exception — the
level is chosen entirely in YAML.

**1. Method escalation** — declared under the function that throws, applies to that function only:

```yaml
service:
  class: com.example.MethodService
  escalations:
    com.example.MockException: handler

handler:
  class: com.example.MethodExceptionHandler
```

**2. Composition escalation** — declared in a `composition:` block at the top of the file,
applies to every function in that file:

```yaml
composition:
  escalations:
    com.example.MockException: handler

service:
  class: com.example.CompositionService

handler:
  class: com.example.CompositionExceptionHandler
```

**3. Global escalation** — application-wide, one file per exception type under
`officefloor/escalation/`, the file name being the fully qualified exception class name. Endpoint
YAMLs need no escalation config; the global handler wires automatically. Use it for
application-wide error responses:

```yaml
# File: officefloor/escalation/com.example.EscalationNotFoundException.yml
handle:
  class: com.example.GlobalExceptionHandler
  method: handleNotFound
```

When one handler class serves several exception types, use `method:` in each escalation file to
pick the method. Global escalation also catches exceptions thrown by governance (for example, a failure committing a
transaction), since governance failures route through the same mechanism.

**Precedence:** method escalation → composition escalation → global escalation. An endpoint can
always override a global handler by declaring its own.

### Unhandled exceptions

If no method, composition, or global escalation matches, WoOF sends the failure to the client. An
`HttpException` is sent with its status; any other exception is sent as a 500 error.

## `govern:` — cross-cutting concerns

Wrap a function's execution with governance — such as a database transaction or auditing — using a
`govern:` list. Governance is named once and applied per function:

```yaml
# apply audit governance around the function
service:
  class: com.example.GovernedService
  govern: [ audit ]
```

### Transactions

Wrap JPA `EntityManager` use in a transaction with `JpaTransactionGovernanceSource` from
`officejpa`. For a plain JDBC `Connection`, use `JdbcTransactionGovernanceSource`
(`net.officefloor.jdbc`) from `officejdbc` in the same way.

```yaml
# File: officefloor/govern/transaction.yml
governance:
  source: net.officefloor.jpa.JpaTransactionGovernanceSource
```

```yaml
# officefloor/rest/article/{id}.PUT.yml
load:
  class: com.example.LoadArticle
  govern: [ transaction ]
  next: save

save:
  class: com.example.SaveArticle
  govern: [ transaction ]
```

List the governance on **every** function it covers. The transaction spans those functions,
commits when the flow leaves them normally, and rolls back when an exception escapes them and is sent
as a 500. When an escalation handler handles the exception, the `govern:` of the handler decides:

| Handler | What happens to the transaction |
|---|---|
| Does not list the governance | Rolled back before the handler runs |
| Lists the same governance | Continues with the handler, and commits once the handler completes normally |

This is the same for a handler in the endpoint's file and a global handler under
`officefloor/escalation/`. So list the governance on a handler only to keep the changes made before
the exception. This matters most for a global handler, as it handles the exceptions of every
endpoint and would commit changes that only got part way. Without the governance, the
`EntityManager` or `Connection` commits at the end of the request even when an error response is
sent.

### Defining governance

Each governance is defined by a YAML file under `officefloor/govern/`, the file name being the
governance name used in `govern:`:

```yaml
# File: officefloor/govern/audit.yml
governance:
  class: com.example.AuditGovernance
```

## `secure:` — HTTPS only

Require HTTPS for an endpoint by setting `secure` in its `composition:` block:

```yaml
# officefloor/rest/account.GET.yml
composition:
  secure: true

service:
  class: com.example.AccountService
```

A YAML file named without a `.METHOD` part is a **path config** file rather than an endpoint. Its
top-level `secure:` is inherited by every endpoint at and below that path, so one file secures a
whole subtree:

```yaml
# File: officefloor/rest/account.yml  → HTTPS for everything under /account
secure: true
```

The endpoint's own setting is used first, then the nearest path config up the path.

### Roles

How users log in is configured under `officefloor/security/`. `security:` then restricts endpoints to
users with a role, naming the file in `officefloor/security/` (here `Basic.yml`). It is inherited in the
same way:

```yaml
# File: officefloor/rest/staff.yml  → everything under /staff
security:
  Basic:
    any-role: [ staff, manager ]
```

```yaml
# File: officefloor/rest/staff/pay.GET.yml  → only this endpoint
composition:
  security:
    Basic:
      any-role: [ manager ]
```

* `any-role` — the user must have at least one. The nearest `any-role` is used.
* `all-roles` — the user must have every one. Those of the paths above are added, unless
  `inherit-all-roles: false`.

A user not logged in receives a 401, and without the role a 403. See the
[Role tutorial](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/security/RoleHttpServer).

## Other configuration folders

Alongside `officefloor/rest/`, endpoints can draw on:

* `officefloor/objects/` — managed objects (state) injected into functions, such as a `DataSource` or `EntityManager`
  (see [Objects of the same type](#objects-of-the-same-type))
* `officefloor/suppliers/` — suppliers providing a library of managed objects from one declaration
* `officefloor/teams/` — teams (thread pools) assigned to functions by their dependencies
* `officefloor/escalation/` — global exception handlers, named by exception class
* `officefloor/govern/` — governance definitions referenced by `govern:`
* `officefloor/security/` — HTTP authentication

Each folder can be moved with a system property, such as `officefloor.rest.directory`.

### Objects of the same type

With two objects of the same type, such as two databases, each is chosen by its qualifier. This is the
file name, or the `qualifier:` if configured. Functions and classes use `@Qualified("archive")`.

Objects without code to annotate, such as a `Connection` or `EntityManager`, have the qualifier of their
dependency configured by its type:

```yaml
# File: officefloor/objects/ArchiveConnection.yml
managed-object:
  source: net.officefloor.jdbc.ConnectionManagedObjectSource
  qualifier: archive
  dependencies:
    javax.sql.DataSource:
      qualifier: archive        # uses officefloor/objects/archive.yml
```

See the [Qualifier tutorial](https://github.com/officefloor/OfficeFloor/tree/master/tutorials/native/persistence/QualifierHttpServer).


## Putting it together

```yaml
# src/main/resources/officefloor/rest/greeting.POST.yml  →  POST /greeting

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

Each function class declares only its own dependencies, and OfficeFloor injects them. No function
knows about the others. The YAML file is the complete specification of the endpoint.

See the [tutorials](tutorials.md) for these keys in runnable applications.
