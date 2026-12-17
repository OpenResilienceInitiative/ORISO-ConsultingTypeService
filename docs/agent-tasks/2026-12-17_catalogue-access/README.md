# Catalogue access and agency searches

A platform administrator can search across organisations without fetching a complete
topic catalogue for every organisation. Existing clients can keep reading one catalogue
at a time. Registration, consulting type discovery and application settings retain their
public reads.

## Compatibility and rollout

**The HAL list now rejects `perPage` above 1,000 with HTTP 400.** Check callers of
`GET /consultingtypeadmin/consultingtypes` before rollout. Larger requests must follow
the page links. The limit applies at the HTTP boundary. The internal service retains its
legacy handling of page numbers and sizes. It still loads and sorts the underlying list
in memory, so the response cap does not bound MongoDB work.

The published parameter documents the bound through `x-server-maximum`, its description
and the 400 response. Generated clients that ignore extensions must enforce the limit
themselves. The existing provider compatibility check rejects a new native `maximum`
on this parameter. Its rules and exceptions are unchanged. The passing schema check alone
does not establish that all existing callers respect the new runtime bound.

The provider specification now also records the existing HTTP 204 response from
`GET /consultingtypes/bytenant/{tenantId}/full` when the tenant has no consulting type.
The response has no body. A successful lookup still returns the full object with 200.
The additive correction passed compatibility checks against the previous provider
and the UserService, AgencyService and TenantService consumers. Pin the updated provider
before adding 204 to a consumer specification, since the earlier provider omitted it.

Deploy the provider before enabling batched agency search. For an internal catalogue
request, send the resolved `tenantId` to the short service hostname. The resolver
interprets a dotted hostname as a tenant subdomain and cross-checks the header. The
gateway must strip untrusted tenant headers on routes without a subdomain.

## Topic reads

The HTTP paths below are relative to the service. A gateway may add `/service`.

| Request | Behaviour |
| --- | --- |
| `GET /topic/public` | Active topics, available during registration without a token. |
| `GET /topic` | All topics, including inactive entries, for an authenticated caller. |
| `GET /topic/batch/tenants?tenantIds=22,33,11` | Agency search projection, available only to a platform administrator with an effective tenant context of zero. |

With `multitenancy.enabled=true`, the first two reads are scoped to the resolved tenant
even for the platform administrator. The batch additionally requires a bearer token
with the realm role `tenant-admin` and tenant claim zero. A tenant administrator of a
particular organisation, a task identity or a caller in a nonzero request context
does not qualify. The batch denies tokens with the `technical` role even if they
also carry `tenant-admin`. A platform administrator can also have the `agency-admin`
role. Numeric tenant claims must represent an exact integer in the signed 64-bit range.
The shared authorisation parser rejects fractional and overflowing numbers instead
of allowing them to resolve to tenant zero.

The batch accepts 1–100 distinct positive tenant IDs. It returns one entry per requested
tenant in input order. Each entry contains topics in ascending ID order or an empty
array. Each topic carries only its ID, localized name and description, internal identifier
and status. An empty catalogue represents a successful lookup. An access refusal or a
failed query must reach the client as an error.

With `multitenancy.enabled=false`, including the shared catalogue used in single-domain
deployments, use one authenticated `GET /topic`. Supplying `tenantId: 0` does not enable
the batch. Both modes retain the existing translation order of the `lang` cookie,
weighted `Accept-Language` preferences, then German. Service clients can forward the
chosen language through `Accept-Language` when they set no language cookie.

## Security and route coverage

The filter chain grants GET and HEAD for the existing basic, extended and full
consulting type reads, groups, HAL discovery and list, public settings, active topics,
topic groups, bundled topic icons, documentation and health/build information.
The legacy HAL list uses the same public extended representation as individual reads.
Its historical path contains `admin`. The two HAL endpoints have no write operations.
Tenant resolution still applies where it did before.

Topic management, settings management and consulting type writes require authentication
and retain their role, task identity, tenant and CSRF checks. Unassigned methods and
paths are denied even for privileged callers. Anonymous callers generally get 401 and
authenticated callers get 403. Tenant resolution or CSRF can reject the request earlier.

A separate Spring Security filter previously handled `GET /logout` and `POST /logout`
before the route rules. Both methods returned a 302 browser redirect on the local server,
including for a platform administrator. This stateless API has no local session to close.
Disabling its browser logout filter lets these requests follow the same deny rule as
other unassigned paths. The identity provider's own logout flow is unchanged.

`ApiRouteContractIT` compares service-owned Spring MVC registrations with the provider
YAML files under `api/`. Framework routes such as Actuator and error dispatch are
outside this comparison. The shipped PNG icon handler is an explicit static asset
exception. The historical authenticated `GET /topic/{id}` is marked unimplemented in
the contract and still has the generated default response. The check rejects new
unimplemented default handlers.

## Request host for tenant resolution

A local multi-tenant registration using the service IP as the HTTP host returned
500 on lookup and creation. The name parser rejected the address and attached
the input to the exception. The three new invalid-host assertions reproduced
this in isolation. The extractor now denies an invalid name without retaining
the input. Returning an empty subdomain would have allowed header fallback.
The filter already handles this denial as HTTP 403. Send a valid service name
for internal traffic. Valid tenant domains keep their precedence over the header.
`TenantRequestHostTest` covers an IPv4 address, an IPv6 address, an invalid DNS
label, two local service names and an ordinary tenant domain.

### Paths that do not need a tenant

Eight negative filter cases showed that a substring match skipped resolution for
similar names and nested paths. The old matcher also copied and searched its list in
parallel per request. The new filter compares the path within the servlet context to
a fixed set of global routes. Only health probes have a subtree. In particular the
settings routes are the five paths from the application settings contract. An additional
global route needs a specific exemption and its own access policy. The filter does not
log raw request paths. The role and CSRF rules for settings writes are unchanged.

The negative tests exercise dispatch into a filter chain. They do not establish
access to any particular record through a deployed route.

## Local verification

The base for this change is `dev` at `f3a8f934`. Run from the repository root with
JDK 21, Docker, the Python contract dependencies, Redocly CLI 2.40.0 and oasdiff 1.17.0.

```sh
python3 -m pytest -q tests/contracts tests/ci
./mvnw -B -Dtest=CatalogueAccessIT,PublicTopicListTenantIsolationIT,ApiRouteContractIT,ActuatorControllerIT,AuthorisationServiceTest,TopicServiceTest,HttpTenantFilterTest test
./mvnw -B -fae verify
```

The verify lifecycle runs the normal unit and integration test executions, builds the
Spring Boot JAR and checks formatting. It excludes `RealTaskTokenAuthorizationIT`,
which needs a separate identity provider fixture.

After the host and path checks, the clean Java 21 verification passed 352 unit
tests and 391 integration tests with no failures, errors or skips. Maven ran
the unit group twice. The 743 distinct tests in 99 reports count it once.
The final JAR contained the patched sanitizer and Guava versions listed below.

A separate run with a disposable Keycloak instance passed all five
`RealTaskTokenAuthorizationIT` cases without skips.

### Registration across both runtime images

Using the packaged services and fresh MariaDB and MongoDB instances, a
platform administrator and the signed setup wizard each completed a
registration in both catalogue modes. Before creation the assignment
check returned 404 and the full catalogue lookup returned 204. Creation
returned 200, then the assignment check returned 204 and the original
reservation check returned 404. A second reservation of the same ID
returned 409 and left the stored catalogue record unchanged. With separate
catalogues, a direct numeric host returned 403 without echoing the address.
The same calls used a service hostname for valid tenant resolution.
No shared identity provider, ingress or data was involved.

An additional save sequence used the generated TenantService client
against the catalogue image. In each mode the client checked for absence,
created the initial record, loaded it, changed two settings in sequence
and reloaded the result. The text-only change retained delivery, formality,
video call and further steps settings. Repeating the last change did not
send another PATCH.

```text
GET, POST, GET, PATCH, PATCH, GET
```

```text
Catalogue JAR    7c8d94bc65d983f3f357342abcc90f769e0e61a971283f24618eb2ffaa3c1c1d
Catalogue image  sha256:a182c36bd6fc2cc73e68d6e4c5b921d8dd33d68b0d7663a418930600f50a3246
Tenant image     sha256:b7e4ff9dddb98b7b083f19c9758c7e58845b6a09a7f11e6d26db65cd17bd274e
```

To check the provider bundles against the same base with the existing exception files,
use a temporary checkout of the base and an empty output directory.

```sh
work=$(mktemp -d)
export REDOCLY_VERSION=2.40.0
git worktree add --detach "$work/base" f3a8f934
scripts/contracts/publish-provider-contracts.sh "$work/base" "$work/before"
scripts/contracts/publish-provider-contracts.sh . "$work/after"
scripts/contracts/verify-provider-compatibility.sh "$work/before" "$work/after" \
  contracts/topic-format-correction-96.md contracts/dpa-signing-mail-removal.md
git worktree remove "$work/base"
```

The two new contract tests initially failed because the batch operation and the HAL
page bound were missing. A further test exposed the missing 204 declaration on the
tenant lookup. The updated specifications passed all 31 Python tests and six subtests.
The provider compatibility check passed for all four bundled files.

The initial Spring run kept the base controller mappings and production classes.
Of 71 tests, 38 assertions failed and two requests raised unhandled tenant resolution
exceptions. The old service returned 404 for the proposed batch path with a platform
administrator token and context zero. It returned 200 for `perPage=1001` and sent
unsupported methods through to MVC. The route comparison identified the new batch
operation and the existing icon handler. The comparison now includes that one asset
exception explicitly.

After implementation, the three focused suites plus `ActuatorControllerIT` passed
77 tests through the JUnit Platform launcher, using the Maven test classpath and
OpenAPI Generator 7.27.0. They include the 100-tenant request with one prepared
statement, rejection of 101 IDs, empty and duplicate input, role and tenant denials,
and the five-item HAL field comparison. The four existing overload-order warnings
in the touched converter and facade were resolved by grouping their overloads.
The project Checkstyle rules and Google Java Format 1.22.0 passed on all touched Java.

Additional negative tests on the first implementation reproduced HTTP 200 for a
mixed technical and administrator token and for the fractional tenant claim `0.5`.
An authorisation unit test also showed a number outside the signed 64-bit range
wrapping to zero. After adding the batch role check and exact conversion, all 107
tests in the seven focused classes passed in a single JUnit Platform run.

A follow-up check ran `CatalogueAccessIT` against Tomcat on a random loopback port.
All four logout cases failed with redirects before disabling the filter. All 53
tests in the class then passed. With valid CSRF headers and cookies, anonymous GET
and POST returned 401, and the same requests from a platform administrator returned
403. None returned a redirect. The integration test supplies a local JWT decoder.

### Disposable service checks

The local Spring service ran on a random loopback port with disposable MariaDB 11.4
and MongoDB 7.0.2 containers, local Liquibase migrations, default topic seeding
disabled and a temporary RSA signing key and JWK endpoint. The fixture contained
active topics 11 and 22 belonging to tenants 11 and 22 respectively. Each topic
had distinct English and German values. Tenant 33 had no topics. The clients used
a short loopback hostname to exercise header-based resolution without a subdomain.

The same requests were made in two separate Spring processes. Each mode included
sequential requests followed by 40 concurrent reads mixing both tenants and languages
across four workers. The tests also checked anonymous, non-platform and wrong-context
requests. The two clients used separate synthetic tokens appropriate to their calls.

| Mode | UserService | AgencyService |
| --- | --- | --- |
| Per-tenant catalogues | Nine map lookups, four HTTP calls | Six individual reads and two batch reads |
| Shared catalogue | Nine map lookups, four HTTP calls | Two individual reads and no batch calls |

The UserService also made one request for the authenticated list and one
for public topic data. Neither reused the authenticated map entry.
The four-worker HTTP check exercised the
provider independently of both client caches. The shared catalogue denied
the admin batch route and the AgencyService issued no batch calls in this
mode. All checks ran again against the final catalogue image.

AgencyService
checked the five projected fields against the existing single-catalogue reads,
including the HTTP 204 response for tenant 33 in per-tenant mode. Both client
checks used generated clients and the Spring cache proxies. The fixtures exercised
loopback HTTP. They did not exercise a deployed gateway, DNS or identity provider.

### Local dependency mirrors

JitPack and the MongoDB download host returned HTTP 403 in this workspace. The local
Maven cache redirected the Everit JSON Schema 1.14.6 artifact to its Maven Central
publication `com.github.erosb:everit-json-schema:1.14.6`. The 105 Java sources matched
the upstream v1.14.6 tag byte for byte and all ten dependency elements matched.
The embedded MongoDB download used the Linux executable from the official
`mongo:7.0.2` image. These workarounds were confined to the local build environment.
These local mirrors require no build-file or CI configuration changes.

## Runtime image checks

The first [image scan](https://github.com/OpenResilienceInitiative/ORISO-ConsultingTypeService/actions/runs/50089853240/job/154432788434)
reported a high-severity sanitizer finding and five affected Ubuntu packages. The updated
Temurin image includes the glibc fixes. Its two shadow packages still needed the Noble
security update. The Dockerfile upgrades only those packages and fails if either version
is below the fixed release. The sanitizer version now matches the other catalogue clients.

The local build reproduced the old versions and verified the corrected JAR and runtime
image with the following checks, without a running service or a live identity provider.

```text
Packaged sanitizer   20211018.2 -> 20260101.1 (CVE-2025-66021)
Guava                33.7.2-jre, unchanged
libc6 libc-bin locales   2.39-0ubuntu8.12 -> 2.39-0ubuntu8.13 (CVE-2026-136270)
login passwd             1:4.13+dfsg1-4ubuntu3.2 -> 1:4.13+dfsg1-4ubuntu3.4 (CVE-2026-150246)

unzip -Z1 target/ConsultingTypeService.jar | grep -E '/(owasp-java-html-sanitizer|guava)-[0-9]'
docker build -t local-catalogue-check .
docker run --rm --network=none --entrypoint dpkg-query local-catalogue-check -W libc6 libc-bin locales login passwd
```

These checks establish package versions. The pull request scan evaluates the built image
against the scanner's current advisory database.
