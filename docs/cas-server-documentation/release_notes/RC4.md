---
layout: default
title: CAS - 8.1.0-RC4 Release Notes
category: Planning
interface_images:
  - src: img_24.png
    alt: Theme builder next to the login page, turning off the password reveal button
    title: The theme builder previews theme properties live, here turning off the password reveal button
  - src: img_25.png
    alt: Login page with external identity providers in a two-column grid before the login form
    title: External identity providers in a grid, placed before the login form
  - src: img_26.png
    alt: Multifactor authentication provider selection shown as cards
    title: Multifactor authentication provider selection as cards
  - src: img_27.png
    alt: Google Authenticator registration with a blue QR code and scratch codes as a numbered list
    title: Google Authenticator registration with themed QR code colors and scratch codes as a list
  - src: img_28.png
    alt: WebAuthn device registration recommending a security key
    title: WebAuthn registration recommending a security key instead of a passkey
  - src: img_29.png
    alt: Attribute consent listing released attributes as cards
    title: Attribute consent with the list layout
  - src: img_30.png
    alt: The logout page with its card placed in each of the nine main content positions
    title: The nine values of the main content position, from top left to bottom right
account_profile_images:
  - src: img_30.png
    alt: Account profile overview with a banner saying the password expires in five days
    title: The overview warns before the password expires, with a shortcut to change it
  - src: img_31.png
    alt: Multifactor devices with Google Authenticator, WebAuthn and YubiKey registration options and new scratch codes
    title: YubiKey registration from the profile, and new Google Authenticator scratch codes shown once
  - src: img_32.png
    alt: Recent sign-ins listing a failed attempt, a successful sign-in and a risky attempt with location and browser
    title: Recent sign-ins from the authentication events
  - src: img_33.png
    alt: Contact methods listing the email address and phone number for one-time codes and passwordless sign-in
    title: Contact methods for one-time codes and passwordless sign-in
  - src: img_34.png
    alt: Tokens listing an access token and a refresh token with the number of access tokens issued from it
    title: Refresh tokens next to access tokens
palantir_images:
  - src: img_35.png
    alt: Palantir system metrics explorer showing HTTP requests with their statistics, a per-minute trend and a breakdown by URI
    title: The metrics explorer, with values in their units, a live trend and a breakdown by tag
release:
  line: 8.1.0 development
  summary: >-
    The fourth release candidate is in progress. This page fills in as changes land on the development branch.
  facts:
    - label: Requires
      value: JDK 25
      url: ../planning/Installation-Requirements.html
    - label: Built on
      value: Spring Boot 4.2
    - value: "636"
      suffix: browser test scenarios
      url: ../../developer/Test-Process.html
    - value: "94%"
      suffix: test coverage
  upgrade:
    - type: action
      title: Theme builder
      text: is turned on by default; turn it off for production with `cas.theme-builder.enabled=false` in theme properties.
      section: Theme Builder
      area: ui
    - type: changed
      title: External identity providers
      text: keep their configured order in the dropdown as well; set `cas.login-providers.sort=true` in theme properties to sort them by name.
      section: Theme Properties
      area: ui
    - type: changed
      title: Error pages
      text: no longer offer the details button unless `cas.error.show-details=true` is set in theme properties.
      section: Theme Properties
      area: ui
    - type: action
      title: OpenID Federation relying parties
      text: registered automatically must send a signed request object or a pushed authorization request with every authorization request.
      section: OpenID Federation
      area: oidc
    - type: removed
      title: Azure CosmosDb
      text: service and ticket registries are removed; move service definitions and tickets to another registry before upgrading.
      section: Tickets & Sessions
      area: tickets
    - type: action
      title: Trusted devices
      text: include the client IP address in the device fingerprint by default, as documented; devices trusted before the upgrade are asked for multifactor authentication once more. Set `cas.authn.mfa.trusted.device-fingerprint.client-ip.enabled=false` to keep the previous fingerprint.
      section: Multifactor Authentication
      area: mfa
    - type: action
      title: Interrupt inquirers
      text: no longer receive the Spring Webflow request context; custom inquirers drop that parameter, and Groovy interrupt scripts receive the logger as their fifth argument.
      section: Authentication Interrupts
      area: ui
    - type: action
      title: Forwarded headers
      text: behind a proxy now follow Spring Boot 4.2; the `X-Forwarded-Prefix` header is ignored unless turned on, and the embedded Apache Tomcat applies it only with the `framework` strategy.
      section: Spring Boot 4.2
      area: operations
    - type: action
      title: SAML2 NameID formats
      text: requested by a service provider's NameIDPolicy are now honored; a format the service provider metadata does not list is answered with InvalidNameIDPolicy. List the format in the metadata or set `requiredNameIdFormat` on the service.
      section: SAML2
      area: saml
    - type: action
      title: SAML2 signing
      text: that is required but left with no usable algorithm by the allowed and blocked algorithm settings now fails with an error instead of sending the message unsigned.
      section: SAML2
      area: saml
    - type: changed
      title: WS-Federation delegated authentication
      text: sends `wreply` set to the CAS login URL; make sure the passive endpoint of the ADFS relying party trust matches it.
      section: Authentication and Session Security
      area: authentication
    - type: changed
      title: Trusted device fingerprints
      text: that use both the browser and the geolocation components with their default order now place geolocation before the browser; devices trusted before the upgrade are asked for multifactor authentication once more. Set `cas.authn.mfa.trusted.device-fingerprint.geolocation.order=6` to keep the previous fingerprint.
      section: Multifactor Authentication
      area: mfa
    - type: action
      title: Multitenancy
      text: keeps tickets in their tenant; applications of a tenant validate tickets and request proxy tickets at that tenant's URL, and an `X-Tenant-Id` header that names another tenant than the URL is refused.
      section: Authentication and Session Security
      area: tickets
    - type: action
      title: Multitenancy devices and consent
      text: Google Authenticator devices and consent decisions only apply in the tenant they were registered or made in; devices and decisions recorded outside of any tenant no longer apply at a tenant's URL, so users register a device or consent again there.
      section: Authentication and Session Security
      area: mfa
    - type: changed
      title: The multitenancy endpoint
      text: shows passwords, keys and other secrets in tenant definitions as `******`; posting a definition back with `******` keeps the stored value.
      section: Authentication and Session Security
      area: operations
    - type: changed
      title: etcd configuration source
      text: keeps the values it read at startup or at the last refresh. The `etcdClient` bean is replaced by `etcdClientFactory`, which returns a new client each time; a deployment that overrode `etcdClient`, for example to add credentials or TLS, overrides `etcdClientFactory` instead.
      section: Other Stuff
      area: operations
  spotlight:
    section: Theme Properties
    kicker: User interface
    title: Shape the CAS Screens From Theme Properties
    images: interface_images
    summary: >-
      Login, error, multifactor and consent screens gain theme properties, each previewed live in the new theme builder.
    points:
      - Identity providers move before or after the login form, in a stack, a grid or a row, with their own sort and dropdown threshold.
      - Multifactor selection, Google Authenticator, WebAuthn and consent screens choose their layout, what they show and what they recommend.
      - QR codes take their size, colors and margin from the theme, and device names can start empty, random or with the username.
      - The main content of every page can sit anywhere on a 3x3 grid, from the top left to the bottom right of the screen.
  highlights:
    - section: Theme Builder
      summary: Edit theme properties and custom.css from the CAS header, preview live and download both files for an overlay.
    - section: Theme Properties
      summary: Over twenty new theme properties for the login form, identity providers, errors, multifactor, QR codes and consent.
    - section: Account Profile
      summary: Sign-in activity, contact methods, refresh tokens, usage policy, impersonation, QR devices and password expiry in the profile.
---

{% include variables.html %}

{% include release-digest.html %}

## New & Noteworthy

The following items are new improvements and enhancements presented in this release.

### OpenRewrite Recipes
{: data-area="operations"}

CAS continues to produce and publish [OpenRewrite](https://docs.openrewrite.org/) recipes that allow the project to upgrade installations
in place from one version to the next. [See this guide](../installation/OpenRewrite-Upgrade-Recipes.html) to learn more.

### Graal VM Native Images
{: data-area="operations"}

A CAS server installation and deployment process can be tuned to build and run
as a [Graal VM native image](../installation/GraalVM-NativeImage-Installation.html). We continue to polish native runtime hints.
The collection of end-to-end [browser tests based on Puppeteer](../../developer/Test-Process.html) have selectively switched
to build and verify Graal VM native images and we plan to extend the coverage to all such scenarios in the coming releases.

### Testing Strategy
{: data-area="project"}

The collection of end-to-end [browser tests based on Puppeteer](../../developer/Test-Process.html) continue to grow to cover more use cases
and scenarios. At the moment, total number of jobs stands at approximately `636` distinct scenarios. The overall
test coverage of the CAS codebase is approximately `94%`.

- {: .changed data-area="project"} MariaDB integration tests and functional test scenarios use port `3307`, so they can run
  alongside the MySQL tests on `3306`.
- {: .changed data-area="project"} Browser tests now cover service matching strategies (literal, starts with, full and partial
  regular expressions), throttled ticket-granting ticket timeouts, per-service service ticket, proxy ticket and proxy-granting
  ticket expiration policies, single sign-on participation policies (never, last used time, authentication date), per-service
  security headers, encrypted, pattern matching, linked, environment and Groovy script attribute release policies, the
  anonymous username provider, multifactor bypass by remote address, request header and credential type, and the REST
  multifactor trigger (`cas.authn.mfa.triggers.rest.url`{: .cas-setting}).
- {: .changed data-area="project"} Browser tests now cover OpenID Connect front-channel logout, refused hybrid and unauthorized
  response types, encrypted user info and introspection responses, JWT refresh tokens, optional ID token encryption, token
  revocation with its cascade from refresh tokens to access tokens, WebAuthn signature counters, user verification and
  attestation, and Google Authenticator replay protection with custom code length, time step and window.
- {: .changed data-area="project"} Browser tests now sign in with [SPNEGO](../authentication/SPNEGO-Authentication.html) against a
  real Kerberos KDC: the browser presents a Kerberos ticket and is signed in without a password, with and without
  `cas.authn.spnego.principal-with-domain-name`{: .cas-setting}, and falls back to the login form when it has no ticket.
- {: .changed data-area="project"} Browser tests now cover refusal paths of the CAS protocol and its security controls:
  validation error codes and per-service supported protocols, refused and mismatched proxy callbacks and multi-hop proxy
  chains, plain gateway requests, time-based access strategies, global authentication policies (any with try-all, all
  handlers, required handler, not prevented, Groovy and REST), request parameter filtering
  (`cas.http-web-request.pattern-to-block`{: .cas-setting}), actuator endpoint `DENY`, `PERMIT` and `AUTHORITY` access,
  audit action filters with `cas.audit.engine.ignore-audit-failures`{: .cas-setting}, and CAPTCHA verification on the login form.
- {: .changed data-area="project"} Browser tests now cover OAuth refresh token rotation and expiration, rejected client
  assertions and enforced client authentication methods, PKCE on the OAuth endpoints, expired client secrets, tampered request
  objects and logout redirect validation; trusted device fingerprints, expiration and per-service bypass, multifactor bypass by
  request attributes, simple multifactor token expiration and rate limiting, YubiKey verification against a mock server, REST
  authentication account states, password history (`cas.authn.pm.history.core.enabled`{: .cas-setting}), passwordless token
  expiration, and SAML2 signed logout requests, AuthnRequest rejection, artifact resolution, attribute queries and ECP.
- {: .changed data-area="project"} Browser tests now cover OpenID Connect client attestation and JWKS rotation and revocation
  across issued tokens, SAML2 back-channel logout, offline metadata signature trust, persistent NameIDs, signing and encryption
  algorithms, Active Directory and OpenLDAP password policy warnings, X.509 revocation through CRLs, the ticket registry
  cleaner, concurrent ticket validation across nodes, ticket encryption at rest in MongoDb, masking of tickets in logs, and
  strict audit failure handling (`cas.audit.engine.ignore-audit-failures`{: .cas-setting}).
- {: .changed data-area="project"} Browser tests now cover entity id patterns in SAML2 entity attribute release policies,
  requested NameID formats, encrypted settings kept in JDBC and REST configuration sources, SSO sessions read across nodes
  of a JPA ticket registry on MySQL, and WS-Federation delegated authentication between two CAS servers. The Palantir
  browser test is split into six scenarios, one per area of the dashboard.
- {: .changed data-area="project"} Browser tests now cover SAML2 metadata queries (MDQ) against a local server with basic
  authentication and signed answers, service provider metadata served from its backup file while the metadata server fails,
  the OPA, Cerbos, Permify and OpenFGA access strategies when they allow, deny or fail, the CAS back-channel logout message,
  SMS messages for single sign-on notifications, password reset, impersonation, passwordless and account registration, the
  Google Cloud Firestore and Pub/Sub ticket registries, and the etcd configuration source.
- {: .changed data-area="project"} The OpenTelemetry collector used by the tracing and metrics browser tests now logs only
  its warnings and errors instead of every batch CAS exports, and the test waits until the collector accepts data.

### JSpecify & NullAway
{: data-area="project"}

CAS codebase is now annotated with [JSpecify](https://jspecify.dev/) annotations to indicate nullness contracts on method parameters,
return types and fields. We will gradually extend the coverage of such annotations across the entire codebase in future releases
and will integrate the Gradle build tool with tools such as [NullAway](https://github.com/uber/NullAway) to prevent nullness contract violations
during compile time.

### Gradle 9.9
{: .changed data-area="project"}

CAS is now built with Gradle `9.9.2` and the build process has been updated to use the
latest Gradle features and capabilities.

### Spring Boot 4.2
{: .changed data-area="project"}

CAS is now built on top of the general availability releases of Spring Boot `4.2.0` and Spring Framework `7.1.0`,
together with the matching releases of Spring Security, Spring Data, Spring Session, Spring Integration,
Spring Cloud and Micrometer. This minor platform upgrade affects almost all aspects of the codebase
including many of the third-party core libraries used by CAS as well as some CAS functionality.

Please refer to the [Spring Boot Wiki](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes)
for more information on the changes and updates in this release. The changes most likely to affect a CAS deployment:

- {: .action data-area="operations"} Behind a proxy or load balancer, `server.forward-headers-strategy`{: .cas-setting} gives way to
  `server.request.header.forwarded.strategy`{: .cas-setting}, the `X-Forwarded-Prefix` header is ignored unless turned on, and the
  embedded Apache Tomcat applies that header and the standard `Forwarded` header only with the `framework` strategy. See
  [running behind a proxy](../installation/Configuring-Servlet-Container-Embedded.html#behind-a-proxy).
- {: .changed data-area="operations"} The embedded Apache Tomcat sends relative redirects by default, and its servlet-specific
  settings move under `server.tomcat.servlet`{: .cas-setting}.
- {: .changed data-area="operations"} Spring Boot deprecates its [Apache Pulsar](../ticketing/Pulsar-Ticket-Registry.html)
  support, now that Spring for Apache Pulsar has moved to the Apache Software Foundation, and its
  [AppOptics](../monitoring/Configuring-Metrics-Storage-AppOptics.html) metrics export, since AppOptics has been retired.
- {: .changed data-area="operations"} Spring Cloud moves to the `2026.0` release train, with Spring Cloud Config, Bus, Vault,
  Consul, Kubernetes, Eureka and Zookeeper at `5.1`.
- {: .fixed data-area="operations"} [Zipkin tracing](../monitoring/Configuring-Tracing-Zipkin.html) brings in Spring Boot's
  Zipkin and Brave support, which Spring Boot 4 moved into modules of their own. Without them, traces were not reported to
  Zipkin and the Zipkin settings were missing from the configuration catalog.

### Dependencies & Packaging
{: .changed data-area="project"}

- {: .fixed data-area="project"} The vulnerability report of the [dependencies endpoint](../installation/Dependency-Management-Versions.html#actuator-endpoints)
  follows OSV pagination for each dependency, so vulnerabilities past the first page of a result are no longer left out,
  and vulnerability details that cannot be read are reported as errors instead of being dropped silently.
- {: .action} [SCIM provisioning](../integration/SCIM-Provisioning.html) identifies the members of
  a group by `value`, set to the id of the user; it used to send the id in `$ref` alone, which SCIM servers that require
  `value` rejected. Updating a group keeps its existing members as the SCIM server stored them and adds each user once.
  Members that an earlier version provisioned on a SCIM server that stored them without a `value` are no longer
  recognized and should be removed there.
- {: .changed data-area="project"} The CAS web application packages fewer libraries. The [Apache Tomcat](../installation/Configuring-Servlet-Container-Embedded-Tomcat.html)
  flavor no longer carries libraries the embedded container already provides, a second copy of the mail and AspectJ
  runtimes, or the individual Material Design component packages next to the bundled stylesheet and script that CAS serves.
  The [Spring Cloud configuration server](../configuration/Configuration-Server-Management-SpringCloud.html) no longer
  carries the Servlet and Expression Language libraries that its embedded Tomcat already provides.
  Every flavor drops the OSHI system probe, the Metro JAX-WS runtime, the Quartz scheduler and several Apache Commons
  libraries, none of which CAS used, as well as JMS and a handful of other unused libraries, and keeps Velocity, ZXing, the Commons object pool, Commons Collections 4,
  Apache HttpClient 4, Jackson 2, a JAXB runtime, the Nimbus OAuth and OpenID Connect SDK, WebSocket support and
  Spring Integration only with the features that need them; Groovy scripts can still use HttpClient 4 and
  Jackson 2 wherever Groovy scripting is included. CAS
  schedules its background jobs with Spring, and the [WS-Federation](../protocol/WS-Federation-Protocol.html) security
  token service runs on Apache CXF. The `quartz` actuator endpoint, which reported Quartz jobs that CAS never registered,
  is no longer available. The [WebJARs](../ux/User-Interface-Customization-CSSJS.html#webjars-for-javascriptcss-libraries)
  packaged with the web application keep only the files CAS serves; customized views that use other files from a WebJAR
  should add that WebJAR to the overlay. The default Tomcat web application archive shrinks from about 123 MB to about 69 MB.
- {: .changed data-area="project"} Every Gradle build flag can also be supplied as an
  environment variable named after the flag in upper snake case, such as `GENERATE_GIT_PROPERTIES`. Boolean flags now turn off
  when set to `false`, where some used to turn on merely by being defined, and `ignoreJavadocFailures` is no longer inverted:
  Javadoc errors fail the build unless that flag is set.
- {: .changed data-area="project"} The [Spring Cloud Bus](../configuration/Configuration-Management-Clustered.html#actuator-endpoints)
  trace endpoint, which reports bus events sent and the acknowledgments received from each instance, is now documented
  with the other bus endpoints.
- {: .changed data-area="project"} A large number of dependencies and libraries have been updated to their latest versions.

### Theme Builder
{: .new data-area="ui"}

The CAS header has a new palette button, next to the notifications button, that opens a
[theme builder](../ux/User-Interface-Customization-CSSJS.html#theme-builder). It lists every theme property with its
description and current value, and edits the colors, shapes, font, header, footer and background that `custom.css` usually
controls. Changes are previewed live on the page without a reload, including elements that a theme property would turn off,
and the result downloads as a `cas-theme-custom.properties` file and a `custom.css` file ready for an overlay. When the builder
opens on a server that already serves such a `custom.css`, it reads its own block back so the file can keep evolving.
Nothing is saved on the server; the builder is turned on by default and is controlled by the `cas.theme-builder.enabled`
theme property.

### Palantir Search, User Lookup, Service History, Interrupts & Drafts
{: .new data-area="ui"}

[Palantir](../installation/Admin-Dashboard.html) has a search box, opened from the navigation bar or with `Ctrl+K`
(`⌘K` on macOS) or `/`, that goes to any page or section, finds a registered application by name, identifier or service id,
and runs common actions without leaving the keyboard; it reopens with the last search and the last match chosen. The access
page's check now explains its answer: a verdict with its reason, the steps CAS went through, from finding the application
to its required and rejected attributes, the values each rule names next to the user's, and links to the application
and its access strategy, with the last checks kept in the browser. One field takes the application, shows which
registered application CAS resolves it to, and each application's menu can open the check for it; the service access endpoint returns the same
explanation, also when access is refused, naming the application without its definition, and asks an external
authorization service or a script once; chained strategies and activation conditions are shown member by member. The
application wizard edits chained policies: access strategies, their activation criteria and delegated authentication
policies, attribute release policies, their activation criteria, value filters and consent policies, and single
sign-on participation policies, a member at a time. A new *Users* page looks up one user and gathers in one place their
single sign-on sessions, multifactor and trusted devices, consent decisions, resolved attributes, impersonation accounts,
passwordless account, password history, throttled login attempts, the interrupt they would see at login and recent audit events, each with its usual actions
such as ending a session, removing a device or releasing a throttled attempt. The page also lists the user's OAuth and OpenID Connect
access and refresh tokens, which can be revoked one by one or all at once, and previews the attributes an application
would receive for the user, a preview also offered from the application's menu. Only sources with something recorded for
the user are shown, and sources whose actuator endpoints are not enabled are left out. The change history of an application
names who made each change, and compares any recorded version side by side with the current definition or the version before it, and restores the
selected version from the same dialog. Under *Interrupts*, the authentication section shows which
[interrupt](../webflow/Webflow-Customization-Interrupt.html) a user would see at login and what each interrupt
source answered. Under *Impersonation*, the accounts a user may impersonate are shown as cards, each of which can
open attribute resolution for its account.

The JSON editor for application definitions is redesigned: a new definition starts from a gallery of templates, with
many more templates for CAS, SAML2, OpenID Connect, OAuth and WS-Federation applications, filtered by protocol and
searchable, and the editor checks the JSON as it is typed, shows problems on their line, follows the light or dark
theme and can switch to the wizard. Templates of your own can be offered through a folder the dashboard reads. SAML2 applications whose metadata is held by a metadata
manager, such as MongoDB, show that source and link to its management under protocols, and the settings dialog can
reset every preference Palantir keeps in the browser. Features and their modules can be turned off or on from the feature catalog, choosing in one dialog which modules of a feature run;
their feature flags are stored in a chosen dynamic configuration source for the next start, and every switch and
checkbox in Palantir shares one look. System metrics open on a board of
pinned metrics with their current values, units and trends, flagged when usage runs high, and an explorer finds any
metric by name and shows its statistics, a live trend and a breakdown by tag that narrows the metric with a click.
 Zen mode, on <kbd>Shift</kbd>+<kbd>Z</kbd>, puts away the header, navigation bar and footer, and the browser remembers it.
Palantir now opens on a *Home* page of widgets for the server, its health checks and resources, HTTP requests and
runtime metrics, sessions, applications by type and recent changes to applications with who made them, across the
cluster when the service change history is installed, which people can reorder; it is drawn from one summary the server keeps for a
few seconds, so it stays light however many administrators have it open. Attribute definitions are shown as cards
that give each definition's kind, the flags it turns on and the values it sets, with buttons to view, edit or delete it. Single sign-on sessions are cards too, giving when and from which
browser and device the user signed in, how often the session was used and the applications it reached, and so are
Spring sessions, with a bar for how long each has left before it expires for being idle. Registered multifactor
devices are cards as well, flagging the ones that expired. *System Info* lists the CAS modules the server runs, as
cards that can be filtered by name or by kind, and *Home* greets the signed-in administrator by the time of day. *Home* can be
refreshed as a whole or one card at a time without reloading the page, and the health charts include health checks made
of several checks, such as one for each monitored LDAP server. The log stream shows every enabled log source together,
in time order and marked with its source. The *Runtime* card also shows warnings logged, the share of processor time spent collecting
garbage, the heap left after a collection and the open files.

{% include imagegallery.html images=page.palantir_images gallery_id="palantir" %}

Saving an application that someone else changed or deleted in the meantime shows what they changed and asks before
overwriting it, and actions that would change something through a read-only endpoint are disabled with an explanation.
The application wizard can fill a SAML2 service provider from its metadata, read from a URL, pasted, or chosen or
dropped as a file, picking the provider out of an aggregate. When SAML2 metadata management is available, the wizard can also upload a
service provider's metadata to a metadata manager, the same way as under *Protocols*, and point the application at it,
asking which service provider it is when the metadata is an aggregate, or close itself and show that manager's metadata
entries under *Protocols*. A metadata manager backed by a REST service now
reports an upload the service refused instead of treating it as stored. The menu of a SAML2 application checks the health of its metadata:
whether it can be downloaded and holds the service provider, whether CAS resolves it, and when the metadata and the
provider's certificates expire, showing the metadata it read; the separate list of SAML2 metadata sources is removed.
Values held by dynamic configuration sources can be encrypted or decrypted in place from their menu when configuration
security is set up, with an offer to refresh CAS afterwards. Application descriptions show their paragraphs and bold,
italic and underlined text in the application cards and table instead of their markup, and a description of a single
paragraph is saved as plain text. The applications chart, cards and search follow deleted applications as they follow
new ones, and the applications can be filtered by type, such as CAS, SAML2 or OpenID Connect, each listed with how many
applications it has. The wizard keeps Save disabled, naming the required fields still missing, until they are filled in, and a definition without a name or service id is refused with the reason instead of failing on the server. Validating or saving an application definition that CAS cannot read is refused with the reason, rather than reported
as valid, and the wizard keeps the principal attributes of a multifactor policy, with the policy's type, when it
edits an application. It also keeps the contacts beyond the three it shows. Applications can be disabled and enabled from their context menu, selected and exported, disabled, enabled or deleted in bulk, or all deleted at
once after a confirmation. Importing applications accepts YAML definitions and exported zip files as well as JSON, and imports each chosen file
once. A new application in the wizard starts by choosing its type from described cards with a single click; what the
application answers, such as its service id, redirect URI or entity id, is entered with the settings of its protocol,
and the
wizard's fields that take standard values, such as SAML2 NameID formats, signing algorithms or OAuth token types,
suggest them with a short description while still taking any value; the SAML2 entity attributes that
filter metadata suggest the attribute names and values CAS supports, such as entity categories, Sirtfi and the
required subject identifier. The wizard's whitelisted SAML2 signature
algorithms are now saved as whitelisted rather than blacklisted algorithms, and its poll backchannel token delivery
mode for OpenID Connect is saved as `poll`, which CAS accepts, rather than `pull`. The wizard also edits the delegated
authentication policy of an application (allowed identity providers, whether any provider may be used when none is
listed, exclusive use and a Groovy selection script), when the default access strategy checks its attributes, the
attributes and services excluded from consent, and the attribute or Groovy script that limits interrupt
notifications; a CAS application's proxy-granting ticket lifetime is saved with the proxy-granting ticket policy type. The wizard now covers the
remaining policy types: access decided by Cerbos, Permit.io, Amazon Verified Permissions or surrogate rules, OpenID
Connect claims released per scope with claim mappings, SAML2 attribute query and mapped entity attribute release,
matching services by the start of their URL, opting applications out of single sign-on, the salt and attribute of
anonymous identifiers, and the signing and user code options of OpenID Connect backchannel authentication. A pairwise
identifier's salt now shows its value when an application is opened, rather than an unreadable placeholder; pairwise
identifiers can also be computed from an attribute, and an application's identifier generator keeps its type. Opening
an application in the wizard keeps the pattern of a regex proxy policy and the settings of a token exchange policy,
which were emptied as the wizard filled itself in; a token exchange policy is now one type whose impersonation and
delegation settings show together, so a delegation policy no longer opens as an impersonation one, and its required
actor token attributes are saved in a form CAS accepts. Choosing another type of a policy puts that section's switches
back to their defaults, rather than turning off every switch that was on. Applications can be duplicated into the wizard as new applications, and the wizard and the definition editor ask before
closing with unsaved changes, keeping a draft in the browser that can be resumed for up to thirty days; drafts keep no secrets, such as client secrets or passwords. A keyboard shortcut overlay opens
with `?`, and tables and dialogs are easier to use with a keyboard and a screen reader: tables are named, rows with actions
take focus and open their actions with `Shift+F10`, modal dialogs announce themselves, and icon-only buttons are named.

Palantir is hardened against misuse from other sites and pages: changes it makes to the actuator endpoints and to
Palantir itself with the browser's session must carry a CSRF token, while scripts and other clients that authenticate
each request are unaffected; signing in no longer follows a target address given in the request; the session id is no
longer handed to the page; values such as user attributes, tenant ids, identity provider names and usernames are always
shown as text; and the home page names health checks only to those the health endpoint shows its components to.

### Theme Properties
{: .new data-area="ui"}

Several screens can now be adjusted through [theme properties](../ux/User-Interface-Customization-Themes-Static.html),
so they can differ per theme, per application and per tenant, and most of them preview live in the theme builder:

| Screen                      | Theme properties                                                                                     |
|-----------------------------|------------------------------------------------------------------------------------------------------|
| Every page                  | `cas.main-content.position` (`topleft` … `bottomright`, default `topcenter`)                         |
| Login form                  | `cas.login-form.password-reveal.enabled`, `cas.login-form.caps-lock-warning.enabled`                 |
| Login card                  | `cas.login-side-panel.position` (`start`, `end`), `cas.login-providers.position` (`after`, `before`) |
| External identity providers | `cas.login-providers.layout` (`stacked`, `grid`, `inline`), `.select-threshold`, `.sort`             |
| Password management links   | `cas.pm-links.forgot-password.url`                                                                   |
| Error pages                 | `cas.error.show-message`, `cas.error.show-details`                                                   |
| WebAuthn                    | `cas.webauthn.authentication.show-device-details`, `cas.webauthn.registration.recommended`           |
| Google Authenticator        | `cas.gauth.registration.show-secret-key`, `.scratch-codes` (`chips`, `list`), `.show-print`          |
| QR codes                    | `cas.qr-code.size`, `cas.qr-code.foreground`, `cas.qr-code.background`, `cas.qr-code.margin`         |
| Multifactor authentication  | `cas.mfa.selection.layout` (`list`, `grid`, `cards`), `cas.mfa.device-name.prefill`                  |
| Attribute consent           | `cas.consent.show-attribute-values`, `cas.consent.layout` (`table`, `list`)                          |

The main content position places the content of every page in a 3x3 grid on the screen: top, middle or bottom, and
left, center or right, as in `middleleft` or `bottomright`. Pages taller than the screen still start at the top and scroll,
and Palantir keeps its own layout.

Defaults keep the screens as they were, with two exceptions: external identity providers keep their configured order in
the dropdown that replaces the buttons once there are more than ten, and the error page offers its details button only
when `cas.error.show-details` is turned on, in which case it now shows the stack trace the server includes rather than an
empty box. QR codes for Google Authenticator, WebAuthn and QR code login use the QR code properties of the theme that
applies to the request; their size stays between `100` and `1000` pixels, and a foreground that is not darker than the
background falls back to black on white so the code remains scannable. Device and account names suggested when
registering trusted devices, Google Authenticator, YubiKey or WebAuthn devices can start empty, random or with the
username.

- {: .fixed data-area="ui"} [Themes](../ux/User-Interface-Customization-Themes.html) other than the default one, including themes chosen per
  application or per tenant, now inherit `cas-theme-custom.properties` before falling back to `cas-theme-default.properties`.
  Theme files found under the template prefixes now apply regardless of the browser language; they used to be ignored for
  languages other than English, and the aggregate theme source only honored them for an exact `en` request.

### Account Profile
{: .new data-area="ui"}

The [account profile](../registration/Account-Management-Overview.html) shows more of what CAS knows about the user:

| Section                    | What it shows                                                                                          |
|----------------------------|--------------------------------------------------------------------------------------------------------|
| Overview                   | Days left before the password expires, from the password policy warning, with a shortcut to change it. |
| Sign-ins                   | Successful, failed and risky sign-in attempts of the last 30 days from the authentication events.      |
| Contact                    | Email addresses and phone numbers for one-time codes and for passwordless sign-in.                     |
| Tokens                     | Refresh tokens (offline access) next to access tokens; revoking one revokes its access tokens.         |
| Usage policy               | Whether the acceptable usage policy is accepted, and the policy terms.                                 |
| Impersonation              | Accounts the user may impersonate, and on whose behalf an impersonation session runs.                  |
| QR devices                 | Devices authorized for QR code login, which the user can remove.                                       |
| MFA devices                | YubiKey registration, new Google Authenticator scratch codes, renaming WebAuthn passkeys.              |

YubiKey registration is offered when the user has no device yet or when
`cas.authn.mfa.yubikey.multiple-device-registration-enabled`{: .cas-setting} is turned on, and an email address for
one-time codes can be added when `cas.authn.mfa.simple.mail.accepted-email-pattern`{: .cas-setting} is set.

{% include imagegallery.html images=page.account_profile_images gallery_id="account-profile" %}

- {: .fixed data-area="ui"} Descriptions of applications keep their paragraphs and bold, italic and underlined text, and any
  other markup is reduced to its text, wherever end users see them: the account profile and the OAuth and OpenID Connect
  consent pages used to show the markup itself, and the service box of the login page and the list of applications after
  login, along with the display name and description from SAML2 metadata, used to render it unfiltered.
- {: .fixed data-area="ui"} The account profile only ends single sign-on sessions, revokes OpenID Connect tokens and removes
  trusted devices that belong to the signed-in user; it used to act on any session, token or device whose identifier was submitted.
- {: .fixed data-area="ui"} The account profile and account management pages follow the shared card, text and border colors of the
  theme, and the light Palantir theme follows the theme's primary and secondary colors.

### Service Registries and Access Strategies
{: .changed data-area="services"}

- {: .changed data-area="services"} The [JPA service registry](../services/JPA-Service-Management.html) reads only the
  identifier and body of each definition, keeps no entities for reads, and no longer deserializes a definition on reload
  when its stored body is unchanged. Deleting a service is a single statement, new services are no longer looked up before
  they are stored, bulk saves flush every `batch-size`{: .cas-setting} definitions, and the service id and name columns
  are indexed.
- {: .fixed data-area="services"} The [JPA service registry](../services/JPA-Service-Management.html) keeps the identifier
  of a service that carries one, such as an imported definition; a database sequence used to replace it. New services
  get a random identifier, as with other service registries.
- {: .fixed data-area="services"} A service whose single sign-on participation policy does not set
  `createCookieOnRenewedAuthentication` (for example the last-used-time and authentication-date policies) no longer
  fails the login flow; such a policy behaves like one that leaves the setting undefined, and the single sign-on
  session is kept when the service does not take part in it.
- {: .changed data-area="services"} Attribute-based activation criteria for [access strategies](../services/Service-Access-Strategy-ABAC-Activation.html)
  and [attribute release policies](../integration/Attribute-Release-Policy-Activation.html) match required values against
  the entire attribute value, like required and rejected attributes; `admin` no longer activates a policy for `sysadmin`.
  Use `.*admin.*` to match part of a value.
- {: .fixed data-area="services"} Importing several applications at once, such as a zip of definitions, no longer fails
  when [service version history](../services/Configuring-Service-Version-History.html) is turned on, and records the
  history of each imported application; it also no longer fails when more than one kind of application, such as CAS
  and SAML2, is registered.
- {: .fixed data-area="services"} [Service replication](../services/Configuring-Service-Replication.html) no longer broadcasts
  every service definition from every node on each reload: a loaded definition is sent only when it differs from the
  replicated copy, and the replicated copies are kept across reloads instead of being cleared, so nodes started later still
  receive every definition. A replicated definition that differs from the local one replaces it instead of being listed twice.
- {: .fixed data-area="services"} When several service registries are chained, a service URL that is not cached is matched
  against the best candidate from every registry by evaluation order, instead of the first registry's match.
- {: .fixed data-area="services"} The [REST service registry](../services/REST-Service-Management.html) no longer publishes a
  loaded event for every service when services are counted or looked up, and counting services while the registry is
  unreachable logs the failure and reports zero instead of failing (for example at startup).
- {: .changed data-area="services"} The [REST access strategy](../services/Service-Access-Strategy-REST.html) calls its endpoint
  once per access decision, without retries, and waits at most 5 seconds for the response; an endpoint that does not answer
  in time denies access. It used to retry up to three times on errors and timeouts, holding the login for the duration.
- {: .fixed data-area="services"} Groovy single sign-on participation policies and Groovy activation criteria for access
  strategies and attribute release resolve their script once, and again only when the script changes or expires from the
  script cache, instead of resolving its location and expressions on every evaluation.
- {: .fixed data-area="services"} [Service replication](../services/Configuring-Service-Replication.html) through Apache Kafka
  keeps one entry per service definition; an updated definition used to be stored next to its earlier versions.
- {: .fixed data-area="services"} A service definition deleted on one node stays deleted across the cluster with
  [service replication](../services/Configuring-Service-Replication.html): the deletion marker is kept instead of being
  removed by the first node that applies it, so nodes that still have the definition remove it rather than sending it
  back. Deletions now also replicate through Apache Kafka, whose nodes used to drop the marker on arrival.
- {: .fixed data-area="services"} With [service replication](../services/Configuring-Service-Replication.html) through Apache
  Kafka, a node reads the replication topic from the beginning when it starts, so it receives the service definitions that
  other nodes loaded before it joined; it used to rely on every node sending all definitions again on every reload.
- {: .fixed data-area="services"} With the services cache turned off (`cas.service-registry.cache.cache-size`{: .cas-setting}
  set to `0`), listing services no longer re-indexes every service it reads, which also made the next service lookup
  read the whole service registry again.
- {: .removed data-area="services"} The deprecated Azure CosmosDb service registry is removed, along with its settings.
  Definitions stored there should be exported and imported into another [service registry](../services/Service-Management.html).
- {: .fixed data-area="services"} The [Permify access strategy](../services/Service-Access-Strategy-Permify.html) denies access
  when the Permify server answers with an error status, instead of trusting the body of the response, and sends an
  `Authorization` header only when a token is defined.

### Tickets & Sessions
{: .changed data-area="tickets"}

- {: .changed data-area="tickets"} Finding a user's Spring sessions kept in the ticket registry reads only the
  session tickets, instead of every ticket the registry holds, which made the lookup slow with many tickets. Ticket
  registries that have no query of their own, such as Hazelcast before this change, now answer it by reading their
  tickets, and Hazelcast answers it from the map of the asked ticket type. With Redis, the keys of those tickets are
  now read from Redis in large batches rather than ten at a time, since finding them walks every key Redis holds.
- {: .fixed data-area="oidc"} An OpenID Connect application with a custom scope is saved without the attribute release
  settings it leaves at their defaults, as applications with standard scopes are; they used to be written out in full.
- {: .changed data-area="tickets"} Looking up the OAuth and OpenID Connect tokens of one user asks the ticket registry for
  that user's access and refresh tokens instead of reading every ticket, so registries that keep track of users, such
  as JPA, MongoDb, Hazelcast, DynamoDb, Cassandra, Ignite, Geode and Google Cloud Firestore, read only that user's
  tokens. Redis keeps an index of each user's OAuth and OpenID Connect tokens and codes, as it does for single sign-on
  sessions, and reads only those. Asking these
  registries for the tickets of one type and user, as other features do, is answered the same way. [Palantir](../installation/Admin-Dashboard.html) shows the tokens of a user with the rest of the user's
  records, without a separate button. How the user is matched, such as whether case matters, follows the registry.
- {: .changed data-area="tickets"} The statistics endpoint reports the number of tickets the ticket registry holds, in
  all and for every kind of ticket, such as sessions, service tickets or OAuth tokens, named after their definitions
  and counted in one pass, instead of reading every ticket and removing the expired ones on each call; expired tickets
  are left to the registry cleaner. Its answer and the counts of the session
  health indicator are kept for a few seconds, so callers in quick succession share one count. Ticket registries count
  tickets per kind the cheapest way their store allows, without reading the tickets: the in-memory registry and those
  built on it by type, JPA with one grouped query (unless tickets are encrypted), MongoDB by the estimated size of each
  collection, Redis with one scan of the ticket keys, asked for ten thousand keys at a time, Hazelcast by map size,
  Ignite and Geode with a count per table or region, DynamoDB through its prefix index and Firestore with a count query
  per collection; Redis also counts sessions and service tickets that way. Other registries read their
  tickets to count them. Palantir's ticket registry chart shows all tickets and a bar for every kind of ticket, refreshed
  once a minute, and its health chart reads the same timed health checks as the *Home* page.
- {: .fixed data-area="operations"} The [audit log endpoint](../audits/Audits.html) returns as many records as asked for
  with an interval as well, the latest first and counted after its filters, instead of every record of the interval.
- {: .new data-area="ui"} The [audit log endpoint](../audits/Audits.html) can count audit records per action and per hour
  over a period of up to a week, as the audit storage counts them for the whole cluster: databases with one grouped query,
  MongoDB with one aggregation, and Redis and DynamoDB from hourly counters kept as records are written. A
  [REST audit service](../audits/Audits-REST.html) is asked for its own counts. Other audit storages, such as files, logs
  or Amazon Firehose, report that they cannot count. Palantir's *System Status* page uses it for a sign-in chart:
  succeeded, failed and throttled sign-ins per hour over the last two hours, and multifactor authentication
  triggered, refreshed once a minute. Database audit tables gain an index on the audit date. Every Palantir chart now
  shares one look and color palette in light and dark themes, appears only once it has data to show, and an enlarged
  chart keeps its labels, colors and tooltips and keeps updating while it is open.
- {: .new data-area="ui"} [Palantir](../installation/Admin-Dashboard.html) lists the URLs that answer slowest on
  average, with their longest time, requests and server errors, on *Home* and as a chart on *System Status*, from the
  request metrics the server already keeps. *Home* cards can be hidden, brought back or reset to the original layout,
  and the browser remembers the choice; Home asks the server only for what the shown cards need, so a card that is slow
  to fill can be hidden to take its work off the server.
- {: .new data-area="ui"} Every application in [Palantir](../installation/Admin-Dashboard.html) has a page of its own,
  where every link to an application lands, from *Home*, the charts, the audit log, the search box and the access
  check: its protocol and state, its definition, who may use it and how, its sign-ins over the last two hours and its
  latest changes with who made them, with the actions of its card. Each page of Palantir now fetches its scripts the
  first time it is opened. Lookups that fill a page, such as a user's sessions or devices, show their progress on the
  page with a way to cancel instead of blocking the dashboard, and pages that refresh themselves show when they last
  refreshed, whether a refresh failed or waits while the window is in the background, and can be paused.
- {: .new data-area="ui"} Audit records name what an action was for in a field of their own, the *target*: the id of
  the application signed in to, when CAS knows it, and the multifactor provider that was triggered. Every audit storage
  keeps it, and the [audit log endpoint](../audits/Audits.html) can count records per target as well as per action and
  hour: databases and MongoDB in their query, Redis and DynamoDB from counters kept as records are written, a
  [REST audit service](../audits/Audits-REST.html) through its summary request. Palantir uses it for the applications
  with the most sign-ins over the last two hours, by name, at the bottom of the *Applications* page, where a click on
  an application opens it, and for multifactor authentication per provider on the *System Status* page. The audit
  events table shows the target of each record and opens the application it names. Saving or deleting an application,
  and checking access to one, record that application as well. Records written before this version have no target.
- {: .new data-area="ui"} With [LDAP monitoring](../monitoring/Configuring-Monitoring-LDAP.html), the
  [cluster topology](../high_availability/Cluster-Topology.html) includes the LDAP and Active Directory servers CAS connects to, each listed once however many LDAP features use it: which features use it, how many
  of their pooled connections are on it, whether it answers and when it last did not, its vendor and version, how far
  its replica has come, and for Active Directory its site and the other domain controllers of the domain. Servers named
  by DNS SRV records are listed too.
- {: .action data-area="operations"} [Database audit storage](../audits/Audits-Database.html) adds the `AUD_TARGET`
  column and an index on `AUD_DATE` and `AUD_ACTION` to the audit table. CAS adds them when it updates the schema
  itself; otherwise add them to the existing table before upgrading, or recording audit events fails.
- {: .fixed data-area="services"} Importing an archive of application definitions reads and saves each definition once;
  each one was read by every available format and could be saved twice, which doubled the time an import took. A
  definition in the archive that cannot be read no longer stops the rest, and the import now says how many definitions
  were saved and how many were left out. Archives are held to the same size limits as other imports.
- {: .fixed data-area="protocols"} [CAS 2.0 proxy validation](../protocol/CAS-Protocol-V2-Specification.html) responses list
  each proxy of a chain once; a ticket obtained through several proxies listed each of them as many times as there were proxies.
- {: .action data-area="tickets"} New deployments of CAS, and upgrades to a new CAS version, should always start with a
  clean [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html) table: drop the existing table and let CAS create it.
  Schema updates do not change the type or length of an existing column, and this version changes several of them.
- {: .changed data-area="tickets"} With PostgreSQL, the [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html)
  stores ticket attributes as `jsonb`, and session lookups by attribute, as in delegated OpenID Connect and SAML2 logout,
  can be answered by a GIN index instead of reading every session. The index is not created by CAS: the administrator
  must create it once after the ticket table is created, with the statement on that page. A table created by an earlier
  version keeps a `json` column, on which those lookups fail; start with a clean table or convert the column.
- {: .changed data-area="tickets"} The [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html) stores when each
  ticket expires, including its idle timeout, and indexes it, and the [ticket registry cleaner](../ticketing/Ticket-Registry-Cleaner.html)
  asks only for tickets whose time has passed, with a full scan at startup and hourly; it used to read and decode
  every ticket on every run. With MySQL, the registry streams scans through a server-side cursor (`useCursorFetch`)
  and leaves single-ticket lookups as they were; the defaults can be overridden with
  `cas.ticket.registry.jpa.properties`{: .cas-setting}.
- {: .fixed data-area="tickets"} Looking up sessions by attribute in the [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html)
  no longer fails on MySQL when the caller runs outside a transaction, as delegated OpenID Connect and SAML2 logout do.
  Reading sessions and tickets without a transaction no longer fails on PostgreSQL or MySQL either, as the
  [single sign-on sessions](../authentication/Configuring-SSO.html#actuator-endpoints) and
  [ticket registry](../ticketing/Configuring-Ticketing-Components.html#actuator-endpoints) endpoints, the MCP server
  tools, JMX, OAuth token management and deferred verifiable credential issuance do; outside a transaction the registry
  reads the matching tickets in one of its own. Listing every ticket over JMX or every OAuth token through the
  management endpoint reads the registry in batches instead of loading all of its tickets first, and the JMX ticket
  count is a single count query rather than a read of every ticket.
  Updating a ticket encrypts it once instead of twice when ticket encryption is turned on.
- {: .changed data-area="tickets"} The [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html) updates a ticket with a
  single statement instead of reading the row back first, no longer deletes service tickets twice when a session ends,
  pages ticket listings in the query instead of reading and skipping the rows before the page, and reads tickets without
  keeping copies of them for change tracking. Session queries by attribute bind the attribute values as parameters.
- {: .action data-area="tickets"} With MySQL, the [JPA ticket registry](../ticketing/JPA-Ticket-Registry.html) declares shorter
  `type`, `principal_id` and `parent_id` columns so that its indexes fit MySQL's key length limit; until now MySQL refused
  every one of them. Existing tables need the statements listed on that page. The index on the ticket type alone is gone
  on all databases.
- {: .fixed data-area="tickets"} With the [stateless ticket registry](../ticketing/Stateless-Ticket-Registry.html),
  device codes keep their requested scopes, so tokens issued for an approved device code carry them; the scopes used
  to be dropped.
- {: .action data-area="tickets"} The compact form of tickets kept by the
  [stateless ticket registry](../ticketing/Stateless-Ticket-Registry.html) now carries the resources of OAuth codes,
  access tokens, refresh tokens, device codes and pushed authorization requests, the audience of exchanged access
  tokens and the tenant of ticket-granting, service, proxy and proxy-granting tickets; its format version changes: tickets and tokens
  issued before the upgrade can no longer be read, so users sign in again and clients obtain new tokens.
- {: .changed data-area="tickets"} The [stateless ticket registry](../ticketing/Stateless-Ticket-Registry.html) applies one
  length limit of `512` characters to service and proxy tickets and to OAuth codes and tokens, and logs a warning for longer
  ones; the limit used to be `256` or `384` characters depending on the ticket type.
- {: .removed data-area="tickets"} The deprecated Azure CosmosDb ticket registry is removed, along with its settings.
  Deployments that still use it should switch to another [ticket registry](../ticketing/Configuring-Ticketing-Components.html).
- {: .changed data-area="tickets"} A [logout](../installation/Logout-Single-Signout.html) request now looks up its
  `service` parameter once for all the steps of the logout flow, where every step, and every single logout protocol in
  use, used to look it up again.
  [Redirecting logout to the service](../installation/Logout-Single-Signout.html#redirecting-logout-to-service) looks it
  up once more, and only when `cas.logout.follow-service-redirects`{: .cas-setting} is turned on. Logout requests that
  name unknown services, such as those sent by crawlers, cost far less.
- {: .fixed data-area="tickets"} The [Google Cloud Pub/Sub ticket registry](../ticketing/GCP-PubSub-Ticket-Registry.html) finds its
  topic by its exact name, so a node can no longer subscribe to the dead-letter topic by mistake and miss ticket changes.

### OAuth & OpenID Connect
{: .changed data-area="oidc"}

- {: .fixed data-area="oidc"} Clients registered [dynamically](../authentication/OIDC-Authentication-Dynamic-Registration.html),
  from [client ID metadata documents](../authentication/OIDC-Authentication-Client-ID-Metadata-Documents.html) or
  automatically through [OpenID Federation](../authentication/OIDC-Authentication-Federation.html) are no
  longer given the scopes that register or configure clients, which let such a client obtain a token that registers
  further clients even when registration is protected; clients registered earlier lose them as the service registry
  loads them, and an application that asks for them when it is authorized, or with the JWT bearer, CIBA or pre-authorized
  code grant, is not granted them unless it is registered with them. A client is now given the scopes it asks for in its
  `scope` metadata, or every scope discovery advertises when it asks for none, and the registration response lists the
  scopes, grant types and response types it was given rather than all of those CAS supports.
- {: .fixed data-area="oidc"} Public clients whose token endpoint authentication method is `none`, such as clients
  registered from [client ID metadata documents](../authentication/OIDC-Authentication-Client-ID-Metadata-Documents.html)
  or [dynamically](../authentication/OIDC-Authentication-Dynamic-Registration.html), can exchange their authorization code
  with PKCE alone and use their refresh tokens; such requests used to be refused as if the client had to send a secret.
  Dynamically registered clients that authenticate with `none`, keys or certificates are no longer given a client secret,
  and a client that switches to one of those methods loses the secret it had. A token endpoint authentication method
  that discovery does not advertise is refused, and `client_secret_expires_at` is `0` for a secret that does not expire.
  Such clients receive refresh tokens only when they register the `refresh_token` grant, right after registering
  rather than once the service registry reloads, and public clients receive a new refresh token on every refresh.
- {: .fixed data-area="oidc"} The claims of a [DPoP proof](../authentication/OIDC-Authentication-DPoP.html) no longer become
  attributes of the client that sent it; CAS keeps only the proof and the thumbprint of its key. The client signs its
  proof with a key of its own choosing, so a proof that named another `client_id` could make the token endpoint act
  for that client, for instance to redeem its authorization codes, and other claims reached the client's attributes.
- {: .fixed data-area="oidc"} Security: with [native SSO](../authentication/OIDC-Authentication-NativeSSO-MobileApps.html),
  which is on by default, a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) accepted an ID token
  as the subject token without its device secret, so any client allowed to exchange tokens that held another application's
  ID token could obtain tokens for its user, even once the ID token had expired. An ID token is now accepted only with the
  device secret it is bound to, while its single sign-on session is valid; other requests are refused with `invalid_request`.
- {: .fixed data-area="oidc"} Security: tokens issued by a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html)
  no longer outlive the subject token. They expire no later than the subject token and belong to its single sign-on
  session; they used to start a full lifetime of their own outside any session, so exchanging a token again and again
  kept access alive after the subject token had expired and after logout.
- {: .action data-area="oidc"} Security: an application exchanges tokens issued to other applications only when the
  `allowedSubjectClientIds` of its [token exchange policy](../authentication/OAuth-ProtocolFlow-TokenExchange.html)
  list them, and presents actor tokens issued to other applications only when its `allowedActorClientIds` list them;
  other requests are refused with `invalid_request`. Any application allowed to exchange tokens used to be able to
  turn another application's token into one of its own, and to name any party whose token it held as the actor. An
  actor token bound to a DPoP key or client certificate now needs the same proof as a bound subject token. Without `allowedAudience` in the policy, a requested audience must
  be the client id of a registered application, or the OpenID Connect issuer, and is otherwise refused with
  `invalid_target`; any audience used to be accepted. Applications that exchange or act with tokens of other
  applications, native SSO included, must list them.
- {: .fixed data-area="oidc"} Security: a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) whose
  actor token the policy does not accept is refused; it used to be issued without the actor, impersonating the subject
  instead of acting for it. The actor of a delegated subject token is kept, and nested under a new actor as RFC 8693
  describes; it used to be dropped, so exchanging a delegated token gave a plain token for its subject.
- {: .fixed data-area="oidc"} Refused [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html#errors)
  requests receive the errors of RFC 8693: `invalid_request` for an invalid request, subject or actor token, or one the
  token exchange policy does not accept, and `invalid_target` for a resource or audience the policy does not allow. Most
  of them used to be answered with `invalid_grant`.
- {: .fixed data-area="oidc"} Security: a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) of an
  ID token, as subject or actor, no longer turns the authenticated client into the user. The user of the ID token used to
  take over the client's profile, so it carried the client's attributes next to the ID token's own claims (`aud`, `exp`,
  `sid`, `ds_hash` and the like), the requesting client's attributes could satisfy the `requiredActorTokenAttributes` of
  the token exchange policy for an ID-token actor, and the rest of the request saw the user, or the actor, as the
  authenticated client. The user is now built from the ID token's subject and its user claims alone.
- {: .action data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html#supported-exchanges)
  that requests an ID token returns it the way RFC 8693 describes: in `access_token`, with the token type `N_A` and the
  ID token's own lifetime in `expires_in`, and with no `id_token` member. The response used to carry the ID token in
  `id_token`, next to an access token that was never stored and could not be used, labelled `Bearer`, and the ID token's
  `at_hash` was computed over that token. Clients that read `id_token` must read `access_token` instead. An ID token is
  now issued only to OpenID Connect applications with the `openid` scope, expires no later than the subject token, and
  other requests for one are refused with `invalid_request`.
- {: .action data-area="oidc"} [Native SSO](../authentication/OIDC-Authentication-NativeSSO-MobileApps.html#token-exchange-request)
  follows the specification more closely. An exchange for an access token also returns an ID token when `openid` is
  granted, and a refresh token, in the same single sign-on session, when the application receives refresh tokens. The
  issuer sent as the `audience` no longer becomes the audience of the issued tokens. The device secret is no longer
  recorded as the actor of the issued tokens, is subject to the `allowedActorTokenTypes` of the token exchange policy,
  and is compared exactly and in constant time. An application that does not bypass the approval prompt is refused with
  `interaction_required`, since CAS cannot obtain the end-user's consent without the end-user; applications that use
  native SSO must bypass the approval prompt. The `device-secret` token type no longer needs to be listed in
  `allowedTokenTypes`, which only governs the requested token type. Validating the request no longer looks up the
  application of the ID token twice.
- {: .fixed data-area="oidc"} [Native SSO](../authentication/OIDC-Authentication-NativeSSO-MobileApps.html#refresh-tokens)
  device secrets survive refresh tokens. A refresh request may send its `device_secret`, as the specification asks: a
  valid one is kept and the refreshed ID token is bound to it, and a missing or invalid one is replaced by a new device
  secret with an ID token bound to it. Refreshed ID tokens used to carry neither `ds_hash` nor `sid_ref`, so they could
  not be used for native SSO, and the response carried no device secret either. A device secret is valid while its single
  sign-on session is; with the stateless ticket registry, every refresh issues a new one.
- {: .fixed data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) honors every
  `resource` and `audience` parameter the request repeats, as RFC 8693 allows: each is checked against the application
  and its token exchange policy, and the exchanged token is issued for all of them. Only the first of each used to be
  read, so further targets were neither checked nor granted, and the token's audience was the first audience or else the
  first resource. A `resource` that is not an absolute URI without a fragment is refused with `invalid_target`.
- {: .action data-area="oidc"} Security: the `allowedAudience`, `allowedTokenTypes`, `allowedActorTokenTypes` and
  `requiredActorTokenAttributes` of a [token exchange policy](../authentication/OAuth-ProtocolFlow-TokenExchange.html)
  must match the whole value, still ignoring case, and every requested audience must be allowed. A pattern used to
  match any part of the value, so an allowed `https://api\.example\.org` also allowed `https://api.example.org.evil.com`
  and a required `admin` was met by `not-admin`, and a request passed when any one of its audiences was allowed.
  Policies that relied on partial matches, such as `jwt` for the JWT token type, must spell out the whole value or use
  wildcards, such as `.*jwt`.
- {: .changed data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) reads each
  token, application and single sign-on session it needs once per request: what the validation of the request resolves
  is reused to build the exchanged token. An exchange with an actor token used to read the ticket registry twice for each
  token, and native SSO verified the ID token three times and read its single sign-on session twice.
- {: .action data-area="oidc"} Tokens issued by a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html)
  record the token exchange grant type, which token introspection and access tokens issued as JWTs report as
  `grant_type`, instead of the grant type of the subject token: resource servers that read it see
  `urn:ietf:params:oauth:grant-type:token-exchange`. Exchanged tokens keep how the user signed in, the time, the
  authentication methods and the multifactor authentication context, so their `auth_time`, `amr` and `acr` no longer
  go missing, and access token customizations now apply to them.
- {: .fixed data-area="oidc"} An ID token issued without an access token, for the `id_token` response type or by a
  [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) that asks for an ID token, is built from an
  access token that is never stored. That access token no longer counts toward, or is refused by, the
  [maximum number of active access tokens](../authentication/OAuth-Authentication-TokenExpirationPolicy.html) of the
  application, and it is no longer tracked as a descendant of the single sign-on session, where it took up a slot.
- {: .fixed data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) of a token
  issued to another client issues the exchanged token for a service of the requesting client, as other grants do. It
  carried the service of the other client, which the issuer of token introspection, the attribute release of the user
  profile and ID token, and the count of active access tokens were then based on.
- {: .new data-area="oidc"} The [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) policy of an
  application can require an actor token, `requireActorToken`, so that its exchanges are always delegation and never
  impersonate the subject, and can cap the lifetime of exchanged tokens, `maxTimeToLive`: exchanged access and ID tokens
  and the refresh token of native SSO live no longer than that. Palantir edits both.
- {: .new data-area="oidc"} The [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) policy of an
  application can decide who may act for each user: it names a user attribute that lists the actors allowed to act for
  that user, and other actors are refused. The `act` claim of delegated tokens also names the client the actor token was
  issued to, as `client_id`. Palantir edits the new setting.
- {: .new data-area="oidc"} [Token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) is supported with
  the [stateless ticket registry](../ticketing/Stateless-Ticket-Registry.html): delegated access tokens carry their actor
  in the token itself, so they no longer read as plain tokens for the user there. Tokens without an actor keep their
  format, so tokens issued before the upgrade remain valid.
- {: .new data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) can issue a
  refresh token to applications that are given refresh tokens, as the issued token itself. It expires no later than the
  subject token, the access tokens refreshed from it keep its audience, actor and lifetime limit, and revoking the subject
  token revokes them; stateless ticket registries issue none. An application can also exchange its own refresh tokens
  when its token exchange policy allows it, which Palantir edits; refresh tokens of other applications are always
  refused. Custom extensions that filter released attributes by scope now receive the token as any OAuth token rather
  than an access token.
- {: .fixed data-area="oidc"} The record CAS keeps of the tokens issued from a redeemed authorization code, with
  `cas.authn.oauth.code.remove-related-access-tokens`{: .cas-setting}, no longer counts toward the
  [maximum number of active access tokens](../authentication/OAuth-Authentication-TokenExpirationPolicy.html) of the
  application while it lasts.
- {: .fixed data-area="oidc"} Security: revoking the subject token of a
  [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) revokes the tokens exchanged from it, and
  those exchanged from them in turn. They outlived it before: the revocation endpoint, the refresh token that issued the
  subject token, an authorization code presented again, and the token management endpoint removed only the token they
  were given. Exchanged tokens are recorded under their subject token in a record that expires with them. Deleting a
  refresh token through the token management endpoint now also revokes the access tokens issued from it, as the
  revocation endpoint does.
- {: .fixed data-area="oidc"} Security: tokens issued by a [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html)
  are bound to the [DPoP](../authentication/OIDC-Authentication-DPoP.html) key or client certificate the request proves,
  as tokens of other grants are, and a DPoP-bound or certificate-bound subject token is only exchanged along with proof of
  its key or its certificate. Exchanged tokens used to be plain bearer tokens, and a bound token could be exchanged by
  anyone who held it.
- {: .fixed data-area="oidc"} A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) accepts access
  tokens issued as JWTs, as `jwt` or `access_token` subject and actor tokens. They are verified with the keys of the
  application they were issued to, which OpenID Connect uses to sign them, and everything else comes from the access
  token CAS keeps. They used to be checked against the default keys only and against claims CAS does not issue, so the
  exchange failed.
- {: .fixed data-area="oidc"} [Audit records](../audits/Audits.html) of issued ID tokens and of user profile requests
  name the application by its URL only. They used to record the whole request behind the token, so the client
  credentials of the `Authorization` header, the PKCE `code_verifier`, cookies and other request parameters reached the
  audit log in clear text. Services written to the CAS logs no longer show those request details either.
- {: .fixed data-area="oidc"} Authorization responses returned in the [URI fragment](../authentication/OAuth-Authentication-Clients-ResponseMode.html)
  percent-encode their parameters as the specification requires. A `state` that carried JSON or other reserved characters,
  as 1Password's "Unlock with SSO" now sends, failed the redirect with a server error, and values with `&`, `=`, `#` or
  spaces, such as an `error_description`, reached the application truncated or malformed.
- {: .fixed data-area="oidc"} [Front-channel logout](../authentication/OIDC-Authentication-Logout.html) requests now carry the same
  `sid` as the ID token and the back-channel logout token; the session identifier used to be computed differently, so
  applications could not match it to the session they had recorded.
- {: .fixed data-area="oidc"} Access tokens issued as JWTs can be revoked through the revocation endpoint, and refresh tokens issued as
  JWTs can be redeemed with the `refresh_token` grant; both used to be looked up in the ticket registry without being decoded
  first, so revocation silently did nothing and the refresh request was refused.
- {: .fixed data-area="oidc"} JWT access tokens are no longer signed with keys from the application's own `jwks` that
  are marked for encryption (`"use": "enc"`); when the application publishes only encryption keys, CAS signs with its own
  keys. `jwtAccessTokenSigningAlg` is honored as documented: CAS picks a signing key whose type fits the algorithm,
  and the key's own algorithm only applies when none is configured or the configured one does not fit the key.
  Signatures made with an EC (`ES*`) or RSA-PSS (`PS*`) key are randomized, so such a token is a different string each
  time it is encoded; the ID token's `at_hash` is computed over the access token the response carries.
- {: .new data-area="oidc"} [OAuth relying parties](../authentication/OAuth-Authentication-Clients.html#resource-indicators)
  may request access tokens for specific resources with the RFC 8707 `resource` parameter, limited to the resources listed
  in the service definition's `allowedResources`, with authorization and pushed authorization requests, device
  authorization and CIBA requests, and the password, client credentials, JWT bearer and pre-authorized code grants.
  Other resources are refused with `invalid_target`. Requested resources are added to the access token audience. Redeeming a
  code or refresh token may narrow the access token to some of the granted resources, while the refresh token keeps them all.
  A [token exchange](../authentication/OAuth-ProtocolFlow-TokenExchange.html) issues tokens for its own audience or resource
  only, without the resources of the exchanged token. In request objects, `resource` may be a single value or a list.
  The consent screen lists the requested resources, and a remembered consent decision covers only the resources it was
  given for. Resources can be defined in the Palantir service wizard.
- {: .changed data-area="oidc"} The `allowedResources` of a service definition and of its
  [token exchange policy](../authentication/OAuth-ProtocolFlow-TokenExchange.html) are regular expressions with the same
  rule: every requested resource must match one of them in full, case-sensitively. The token exchange policy used to accept
  a request when any one of its resources was found by any pattern. A token exchange is also checked against the service's
  own `allowedResources` when the service defines them.
- {: .new data-area="oidc"} [Resources every client may request](../authentication/OAuth-Authentication-Clients.html#resources-for-every-client)
  can be listed with `cas.authn.oauth.core.allowed-resources`{: .cas-setting}, in addition to the `allowedResources` of each
  service. CAS allows its own [MCP server](../installation/Admin-MCP-Server.html) endpoint by default, so that clients
  registered dynamically, which cannot list resources themselves, may request access tokens for it. `checkOidcClientResource`
  reports whether the client or this setting allowed a resource.
- {: .new data-area="oidc"} OpenID Connect clients may identify themselves with
  [client ID metadata documents](../authentication/OIDC-Authentication-Client-ID-Metadata-Documents.html), as MCP clients do:
  the client id is an HTTPS URL whose JSON document CAS fetches, checks and registers, refreshes when its cache lifetime ends
  and removes once unused. Documents are only fetched from public addresses, without redirects and up to 5 KB, and these
  clients always see a consent screen that names the host of the client id. Turned off by default; enable it with
  `cas.authn.oidc.registration.client-id-metadata-document.enabled=true`{: .cas-setting}.
- {: .action data-area="oidc"} The keys of an OpenID Connect application defined inline as JSON, as registered through
  [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#automatic-registration) or dynamic client
  registration, are taken as they are; only keystore locations support
  [Spring expressions](../configuration/Configuration-Spring-Expressions.html). OpenID Federation relying parties
  that publish their keys at a URL other than `https` are not registered.
- {: .fixed data-area="oidc"} OpenID Connect applications whose keys change no longer keep being checked against the keys
  cached for their earlier definition until that cache expires.
- {: .action data-area="oidc"} Unsigned JWTs, whose algorithm is `none`, are no longer supported: CAS neither issues nor
  accepts them. Request objects, including those encrypted without being signed, are refused with `invalid_request_object`;
  subject and actor tokens of a token exchange, risk verification tokens and QR authentication tokens must be signed.
  JWT [access and refresh tokens](../authentication/OAuth-Authentication-JWT-AccessTokens.html),
  [JWT service and ticket-granting tickets](../installation/Configure-ServiceTicket-JWT.html) and [JWT authorization
  responses](../authentication/OIDC-Authentication-JARM.html) that would be neither signed nor encrypted are refused
  rather than issued, so deployments that turn off both must turn on signing.
  [ID tokens](../authentication/OIDC-Authentication-Clients.html) are always signed: the `signIdToken` field of OpenID
  Connect applications is removed, from the Palantir service editor and MCP client summaries too, and ignored in existing
  definitions, so applications that turned it off now get signed ID tokens; applications that ask for `none` are
  refused, and dynamic registration refuses `none` with `invalid_client_metadata`.
  `none` as the user info signing algorithm means a plain JSON response, and user info that is only encrypted is signed
  first; [JWT introspection responses](../authentication/OAuth-Authentication-TokenIntrospection.html) are always signed,
  with the default algorithm when none or `none` is set; `none` as an encryption algorithm means no encryption;
  [UMA requesting party tokens](../protocol/OAuth-UMA-Protocol.html#requesting-party-tokens) are signed with their
  keystore. Discovery no longer advertises `none` for ID tokens, user info, introspection, request objects or
  backchannel authentication requests, even when configured, for example with
  `cas.authn.oidc.discovery.id-token-signing-alg-values-supported`{: .cas-setting}. The
  [CAS command-line shell](../installation/Configuring-Commandline-Shell.html) only generates signed JWTs: its JWT
  commands refuse to run without a signing algorithm and secret size, or without a keystore.
- {: .action data-area="oidc"} A request object whose `client_id` differs from the `client_id` parameter of the request is
  refused with `invalid_request_object`, as [OpenID Connect](https://openid.net/specs/openid-connect-core-1_0.html#RequestObject)
  requires, instead of being used for the client it names.
- {: .fixed data-area="oidc"} [DPoP](../authentication/OIDC-Authentication-DPoP.html) proofs are remembered as used for as
  long as their `iat` keeps them acceptable, not only for the lifetime of transient session tickets.
- {: .changed data-area="oidc"} [Encrypted request objects](../authentication/OIDC-Authentication-JWKS.html#encrypted-request-objects)
  now work: CAS decrypts them with the encryption keys it publishes in its JWKS (any rotation state, chosen by `kid`) and
  verifies the nested request object with the client's keys; before, it tried the client's own keys and every encrypted
  request object failed, OpenID Federation relying parties included. Discovery no longer advertises algorithms CAS cannot
  decrypt with: `cas.authn.oidc.discovery.request-object-encryption-alg-values-supported`{: .cas-setting} now defaults to
  `RSA-OAEP`, `RSA-OAEP-256` and the `ECDH-ES` family, without `RSA1_5` and symmetric key wrapping. `RSA1_5` is never
  accepted nor advertised, even when listed, and the encryption keys are read from the keystore once per JWKS cache period
  instead of for every request object, and again as soon as the node sees the keystore change or rotates or revokes its
  keys;
  signing keys are never used to decrypt.
- {: .fixed data-area="oidc"} Elliptic curve keys that CAS generates for its
  [OpenID Connect keystore](../authentication/OIDC-Authentication-JWKS.html#key-types) carry the signing algorithm of their
  curve. P-256 keys used to be tagged `ES512`, which the JWKS published and which made signing with them fail, and a key
  size of `521` produced P-256 keys instead of P-521. Existing keystores are corrected as they are loaded, without new
  keys, encryption keys no longer carry a signing algorithm, and a configured signing algorithm only selects an elliptic
  curve key of the matching curve.
- {: .action data-area="oidc"} An authorization request whose request object cannot be decrypted or its signature verified
  is refused with `invalid_request_object`, as OpenID Connect requires. CAS used to ignore such a request object and carry
  on with the query parameters alone. Request objects signed with `HS256`, `HS384` or `HS512` are
  [verified with the client secret](../authentication/OIDC-Authentication-JWKS-Clients.html#request-objects) of the
  application, which is checked for expiry and decoded as when the application authenticates with it; one that names
  no registered client or verifies with none of its secrets is refused the same way instead of failing with a server
  error. [Backchannel authentication](../authentication/OIDC-Authentication-CIBA.html) requests whose request object
  cannot be verified, or is for another client, are refused with `invalid_request` instead of being answered from their
  other parameters. [Signed backchannel authentication requests](../authentication/OIDC-Authentication-CIBA.html#signed-authentication-requests)
  must be signed with an asymmetric algorithm, name the client as their issuer, be addressed to the CAS issuer and carry
  `exp`, `iat`, `nbf` and `jti`, as CIBA requires; they may not be issued in the future, may be valid for 60 minutes at
  most and are used once. They are verified with the keys of the client that authenticated the request, also when the
  request names no `client_id`, and refused when CAS does not support the request parameter.
- {: .action data-area="oidc"} [Dynamically registered](../authentication/OIDC-Authentication-Dynamic-Registration.html)
  OpenID Connect clients, and [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#automatic-registration)
  relying parties registered automatically, have their redirect URIs matched exactly, case included. Dynamic registration used to join
  them into a pattern where `.` matched any character, so look-alike hosts matched, and `?` was not literal, so a redirect
  URI with a query never matched; automatic registration joined them so that relying parties with two or more redirect
  URIs never matched. Clients registered dynamically before keep their pattern until they update their registration.
- {: .action data-area="oidc"} [Pairwise subject identifiers](../authentication/OIDC-Authentication-Claims-Pairwise.html) of
  clients that CAS registered, dynamically or through OpenID Federation, without a sector identifier URI use the host of
  their first redirect URI, as before. When their redirect URIs name no host, as with native applications, each client is
  now its own sector; such clients used to share a single sector, so their users receive new identifiers. OpenID
  Federation relying parties that ask for pairwise identifiers now receive them; they used to receive the plain user id.
  Clients whose definition carries no salt of their own, which includes clients that CAS registers, calculate them with
  `cas.authn.oidc.core.pairwise-subject-salt`{: .cas-setting}, read when they are used and never written into client
  definitions; without it, federation relying parties that ask for them are not registered, and clients registered
  dynamically are each given a random salt kept with their registration, where they used to get one that changed with
  every restart. Clients registered dynamically before keep such a changing salt until the setting is defined or they
  update their registration. Clients that ask for pairwise identifiers with redirect URIs on several hosts must register
  a sector identifier URI, which must be an `https` URL that can be fetched and lists all of their redirect URIs; the
  sector identifier URI of a federation relying party is fetched and checked the same way. For clients that CAS
  registers, only `http` and `https` redirect URIs on hosts other than loopback ones give a sector host; any other
  redirect URI, such as the private-use scheme of a native application or a loopback redirect URI, puts the client in a
  sector of its own, its client id, whatever it names, so clients registered by CAS with such redirect URIs receive new
  identifiers, and mixing both kinds needs a sector identifier URI. Clients registered dynamically before keep the sector
  they had until they next update their registration, which then gives them the sector described here, and so new
  identifiers, even when their redirect URIs stay the same. Clients defined by hand keep the host read from their
  service id; those whose service id names no host, such as `^https?://app.example.org/.*`, in which the `?` ends what
  is read as the host, or whose sector identifier URI names no host, used to share one sector, and are now each a sector
  of their own and receive new identifiers. A service id whose host is a pattern, such as `^https://.*`, gives that
  pattern as its sector; without a salt of their own, such clients used to get a salt that changed with every restart,
  and with the setting above they now share identifiers. Sectors
  are read the same way when clients register and when identifiers are calculated, and an `http` or `https` redirect URI
  whose host cannot be read is refused. Sector identifier documents of dynamically registered clients are fetched from
  public addresses only, without redirects or retries, within a limited time and size, and must be valid JSON, whatever
  type they are served as. A client configuration update that is refused now leaves the client as it was and is
  answered with `invalid_client_metadata`, and an update keeps the generator of pairwise identifiers the client has.
- {: .fixed data-area="oidc"} [Pushed authorization requests](../authentication/OIDC-Authentication-PAR.html) are
  accepted again when [verifiable credentials](../authentication/OIDC-Authentication-Verifiable-Credentials.html) are
  turned on; CAS answered them with `401` as if they needed a single sign-on session. A wallet that pushes its
  authorization request now receives the credentials named by the `authorization_details` it pushed; CAS issued the
  authorization code without them. Authorization details that cannot be granted are refused with
  `invalid_authorization_details` when they are pushed, instead of after the redirect to the authorization endpoint.
- {: .changed data-area="oidc"} [Pushed authorization requests](../authentication/OIDC-Authentication-PAR.html) that
  fail validation are answered with `400` and the actual error, such as `invalid_request_object` or
  `unsupported_response_type`, as RFC 9126 requires, instead of `403` with a generic `invalid_request`. When pushed authorization
  requests are required, an authorization request without one is refused at every path of the authorization endpoint,
  including encoded ones and the OAuth path under the OpenID Connect base path. Endpoints that require client or token
  authentication now recognize their paths with path parameters, such as `;x=y`, too.
- {: .changed data-area="oidc"} The `aud` of a token introspection response is the audience of the JWT access token: the
  service `audience` (or the client ID) and the token's resources, or the audience requested by a token exchange. It used
  to be the service URL the token was issued for. Custom introspection response generators now receive the registered
  service of the client.
- {: .action data-area="oidc"} OAuth/OpenID Connect clients are held to what they registered. They authenticate with their
  registered method, and only as the client the request names, at the token endpoint and also for
  [pushed authorization](../authentication/OIDC-Authentication-PAR.html),
  [backchannel authentication](../authentication/OIDC-Authentication-CIBA.html), revocation and
  [verifiable credentials](../authentication/OIDC-Authentication-Verifiable-Credentials.html); an access token no longer
  authenticates a client. Clients that use [mutual TLS](../authentication/OIDC-Authentication-AccessToken-AuthMethods.html#mutual-tls-client-authentication)
  must register the subject DN or a subject alternative name of their certificate, unless their client id is exactly the
  certificate's [SPIFFE](../authentication/OIDC-Authentication-AccessToken-AuthMethods.html#spiffe) ID; a subject DN written
  as a regular expression must now match the whole subject, as `CN=([^,]+),O=Example,C=US` does. User profiles keep
  every value of a multi-valued attribute, and the `cas.authn.oauth.csrf-cookie` settings are removed since CAS no
  longer issues that cookie.
- {: .action data-area="oidc"} The page where users approve a [device user code](../authentication/OAuth-ProtocolFlow-DeviceAuthorization.html)
  now carries an approval token tied to the single sign-on session, and an approval without it is refused, so another site
  can no longer make a signed-in browser approve a code. Customized `protocol/oauth/deviceCodeApproval.html` templates must
  add the hidden `approvaltoken` input of the default template to their form. The error messages of the page are now
  defined, under `cas.oauth.device.error.*`.
- {: .fixed data-area="oidc"} OAuth/OpenID Connect follow the specifications more closely.
  [Sender-constrained](../authentication/OIDC-Authentication-DPoP.html) access tokens always require their proof,
  `prompt=login` and `max_age=0` request parameters always lead to a fresh login and `prompt=none` to `login_required`,
  authorization requests
  keep all their parameters through login and [consent](../authentication/OIDC-Authentication-Clients-ScopeApproval.html),
  and refused requests receive the error and challenge the specifications call for instead of a server error. OpenID Connect
  JWT access tokens no longer fail to sign now and then under load.
- {: .fixed data-area="oidc"} [Access strategies](../services/Configuring-Service-Access-Strategy.html) of OAuth/OpenID Connect
  applications see the attributes of the authentication, such as `clientIpAddress`, at the authorization endpoint and when a
  code issued from a single sign-on session is exchanged for tokens, as they do for CAS applications. They used to see only the attributes of the principal there,
  so a strategy that relied on an authentication attribute refused access.
- {: .changed data-area="oidc"} OAuth/OpenID Connect endpoints no longer send the `X-XSS-Protection` header, which browsers
  ignore. Only the `X-Requested-With: XMLHttpRequest` header now marks a script request that is answered with `401` instead
  of a redirect to the login; the `is_ajax_request` header and parameter are no longer recognized.
- {: .fixed data-area="oidc"} [OpenID Connect logout](../authentication/OIDC-Authentication-Logout.html) no longer
  follows any `post_logout_redirect_uri` sent along with a `client_id`. The URI must match the client of the ID token
  hint, one of its logout URLs, or a registered service; otherwise the session ends without a redirect. An ID token
  hint that is not a JWT, names no registered client or whose signature cannot be verified is answered with `400`
  instead of a server error.
- {: .fixed data-area="oidc"} [Client secrets](../authentication/OIDC-Authentication-AccessToken-AuthMethods.html) that
  contain characters such as `%`, `+` or `&` work at the token, introspection and other client authentication endpoints.
  A posted client secret was URL-decoded a second time, which refused or changed it, and a secret sent in the Basic header
  without the form-encoding of RFC 6749, as MCP clients do, is now accepted as sent too.

### OpenID Federation
{: .changed data-area="oidc"}

- {: .action data-area="oidc"} [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#automatic-registration)
  relying parties registered automatically must prove they control their keys. Every authorization request, on the
  OpenID Connect or the OAuth authorization endpoint, wherever they answer and however their path is encoded, carries a signed request object addressed to the CAS issuer, valid
  for 10 minutes at most and used once, or refers to a pushed authorization request for which the relying party
  authenticated itself; the proof is for the client the request is actually for, taken from the request object when the
  request has no `client_id`; at the pushed authorization endpoint, a client assertion must be addressed to the CAS
  issuer only. Requests that fail are refused without a redirect. Entity identifiers must be `https`
  URLs, relying parties authenticate with `private_key_jwt` or `tls_client_auth`, client assertions may be addressed to
  the issuer, and relying parties are registered before client authentication, so a pushed authorization request can be
  the first contact. The end-to-end federation scenario runs against the go-oidfed OFFA relying party.
- {: .changed data-area="oidc"} An [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#trust-anchors)
  OpenID provider trusts the trust anchors defined with `cas.authn.oidc.federation.trust-anchors`{: .cas-setting}, with
  their keys obtained out of band, instead of treating its authority hints as trust anchors and taking their keys from
  whoever answers; without trust anchors, the authority hints are still used, with a warning. Trust chains are resolved
  within bounds, `cas.authn.oidc.federation.max-authority-hints`{: .cas-setting} authority hints per entity and
  `cas.authn.oidc.federation.max-path-length`{: .cas-setting} intermediates, and an entity that could not be resolved is
  not resolved again for `cas.authn.oidc.federation.unresolved-entity-retention`{: .cas-setting}, during which a
  registration that failed to refresh is kept. Each resolution sends at most
  `cas.authn.oidc.federation.max-requests-per-resolution`{: .cas-setting} requests (50), reusing statements it already
  fetched, within `cas.authn.oidc.federation.resolution-timeout`{: .cas-setting} (10 seconds) all requests together, with
  responses limited in size, the TLS settings of CAS and no redirects; at most
  `cas.authn.oidc.federation.max-concurrent-resolutions`{: .cas-setting} resolutions (10) run at once. The time limit
  covers each whole request, host name lookup and TLS handshake included, and requests are only sent over `https` and
  never to link-local, unspecified or multicast addresses, IPv6 forms included, unless a proxy of the JVM resolves
  them: an HTTP proxy, or a SOCKS proxy for host names CAS cannot resolve. A trust anchor that cannot be reached, answer in time or answers with a server error, or whose historical keys
  cannot be read, a sector identifier
  document that cannot be fetched for now, and a resolution that runs out of time or requests or finds no room among the
  running requests make the resolution unavailable rather than failed, so the relying party is not remembered as
  unresolved; a relying party that is not registered yet is then answered with
  `temporarily_unavailable` instead of as an unknown client. Using a trust chain the relying party sent and resolving its
  trust chains share one time limit and request budget. The constraints of subordinate statements (maximum path length, naming
  constraints, allowed entity types) now apply to the trust chains of relying parties and of their trust mark issuers;
  they used to be ignored. A maximum path length must be a whole number that is not negative.
- {: .action data-area="oidc"} [Application keys](../authentication/OIDC-Authentication-Clients.html) published at a URL
  are no longer requested at link-local, unspecified or multicast addresses, and redirects are not followed, so keys
  published behind a redirect must be published at their final location. The
  [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#key-rollover) keystore is replaced at once
  when it changes, so it is never read half written, keeping its permissions and any symbolic link to it. A keystore
  that holds no keys is given new ones, and one that cannot be read stops CAS from starting, where CAS used to sign with
  keys of its own on each node and restart, kept nowhere.
- {: .changed data-area="oidc"} A CAS [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#subordinates)
  trust anchor or intermediate issues subordinate statements that carry only the subordinate's keys, its metadata
  without the fetch, list and trust mark status endpoints, and the `constraints` of its definition rather than a fixed
  `max_path_length`; statements are valid to the second, so lifetimes under a day work. The fetch endpoint answers
  unknown subordinates with `404 not_found` and other failures, such as malformed metadata policies in a subordinate
  definition, with JSON errors, the listing filters by `entity_type`,
  matching the entity types a subordinate definition lists or else those of its metadata, and by `intermediate`, and an issuer defined with a trailing slash is used without it as the entity identifier.
- {: .new data-area="oidc"} The [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#entity-configuration)
  entity configuration of a CAS OpenID provider that issues verifiable credentials also describes it as
  `openid_credential_issuer` and `oauth_authorization_server`, so federation-based wallets can trust the credential
  issuer through its trust chain. Trust marks issued to CAS, defined with `cas.authn.oidc.federation.trust-marks`{: .cas-setting},
  are published as `trust_marks`. Discovery advertises `client_registration_types_supported` only when CAS is a federation
  OpenID provider, and the delegated relying party entity statement endpoint answers `404` for an unknown client instead
  of an empty page.
- {: .new data-area="oidc"} [OpenID Federation metadata policies](../authentication/OIDC-Authentication-Federation.html#metadata-policies):
  a CAS trust anchor or intermediate publishes the metadata policies of its subordinates, along with the operators they
  mark critical, and no longer requires metadata in subordinate definitions. A CAS OpenID provider resolves the metadata
  of relying parties as the specification describes: the metadata their superior states about them comes first,
  operators beyond the standard ones are ignored unless marked critical, `scope` is handled as a list, and superiors can
  only shape entity types the relying party publishes itself. Relying parties whose metadata names no
  `application_type` are registered as `web` applications; their registration used to fail. Relying parties without
  redirect URIs are not registered, and post-logout redirect URIs that contain a comma are left out.
- {: .new data-area="oidc"} An [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#automatic-registration)
  relying party can send its trust chain in its request object or client assertion, which CAS verifies and uses instead
  of resolving the relying party, provided it is not older than the current registration and the request is signed with
  the keys it carries. A relying party that rolls its keys over is no longer refused until its registration expires: a
  request object or client assertion signed with a key its registration does not hold has CAS resolve it again, at
  most once per `cas.authn.oidc.federation.unresolved-entity-retention`{: .cas-setting}.
- {: .new data-area="oidc"} An [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#required-trust-marks)
  OpenID provider can require trust marks of the relying parties it registers automatically, listed with
  `cas.authn.oidc.federation.required-trust-marks`{: .cas-setting}. Each trust mark is checked against the issuers that
  the trust anchor's own entity configuration accepts in `trust_mark_issuers`, verified with its issuer's keys through
  the issuer's own trust chain, its delegation checked when the trust anchor names an owner of the type, and its status
  asked of the issuer when it publishes a status endpoint, which must be an `https` URL. A trust mark that cannot be
  checked for now leaves the relying party unregistered for now, unless another trust mark of its type is valid and
  no required type is missing. A CAS trust anchor publishes the issuers it accepts, defined
  with `cas.authn.oidc.federation.trust-mark-issuers`{: .cas-setting}.
- {: .new data-area="oidc"} CAS can act as an [OpenID Federation trust mark issuer](../authentication/OIDC-Authentication-Federation.html#trust-mark-issuer)
  in any role: the trust mark types it issues and the entities each is issued to are defined with
  `cas.authn.oidc.federation.issued-trust-marks`{: .cas-setting}, and CAS publishes the trust mark, trust mark status and
  trust marked entities listing endpoints. Removing an entity from a type revokes its trust marks of that type. A trust
  anchor also publishes the owners of delegated trust mark types, defined with
  `cas.authn.oidc.federation.trust-mark-owners`{: .cas-setting}. Trust mark requests can be authenticated with
  `private_key_jwt` by subordinates, which then only obtain their own trust marks, optionally or always, using
  `cas.authn.oidc.federation.trust-mark-endpoint-authentication`{: .cas-setting}; only signing algorithms CAS can verify
  are advertised for them.
- {: .new data-area="oidc"} A CAS [OpenID Federation](../authentication/OIDC-Authentication-Federation.html#resolve-endpoint)
  trust anchor or intermediate publishes a resolve endpoint, which returns the resolved metadata, trust chain and valid
  trust marks of an entity for a trust anchor it trusts, as a signed resolve response. Resolutions and entities that
  could not be resolved are remembered for at most `cas.authn.oidc.federation.unresolved-entity-retention`{: .cas-setting};
  a trust mark that cannot be checked for now is left out of the response, which is then not remembered. Resolve requests can be authenticated with `private_key_jwt` by subordinates, optionally or always, using
  `cas.authn.oidc.federation.resolve-endpoint-authentication`{: .cas-setting}; the response is then addressed to the requester.
- {: .new data-area="oidc"} [OpenID Federation keys roll over](../authentication/OIDC-Authentication-Federation.html#key-rollover):
  the federation keystore holds current, future and previous keys, all published in the entity configuration, rotated
  and retired on a schedule (`cas.authn.oidc.federation.rotation.schedule.enabled`{: .cas-setting},
  `cas.authn.oidc.federation.revocation.schedule.enabled`{: .cas-setting}) or through the new `oidcFederationJwks`
  actuator endpoint, which can also revoke a key, for instance when it is compromised. Retired and revoked keys are
  published by the new federation historical keys endpoint. A scheduled rotation or revocation only changes keys that are
  old enough, at half the time between two runs of its schedule, so it does not run again after a restart, and nodes
  that share the keystore file read it again when it changes; in a cluster, the schedules are best enabled on one node.
  Keys are changed on copies and used only once saved. New keystores start with a future key; existing single-key
  keystores keep working, and published keys carry the algorithm they sign with, matching the key's curve. A CAS
  OpenID provider does not use trust chains whose statements do not name their signing key, or that the trust anchor
  signed with a key it has revoked or had retired before, as the historical keys it publishes over `https` show; they
  are read through the entity configuration fetched from the trust anchor, never one a chain carries, and a trust anchor
  whose historical keys cannot be checked is not trusted. Trust marks signed with a key that is retired but not revoked
  remain valid until they expire.
- {: .new data-area="oidc"} CAS as a [verifiable presentation verifier](../authentication/OIDC-Authentication-Verifiable-Credentials.html#openid-federation-verifier)
  can identify itself to wallets with the OpenID4VP `openid_federation` client identifier prefix, chosen with
  `cas.authn.oidc.vc.presentation.client-identifier-prefix=OPENID_FEDERATION`{: .cas-setting}: the client identifier is
  the entity identifier of CAS, request objects are signed and named by `kid` and carry no client metadata, and wallets
  read the `openid_credential_verifier` metadata (keys, response URI, formats) from the CAS entity configuration through
  its trust chain. Encrypted responses then use the encryption keys of the OpenID Connect keystore (`ECDH-ES` or
  `RSA-OAEP-256`), in any rotation state, instead of a key per request. Request objects under any prefix are now signed
  with the algorithm of the signing key's curve (`ES384`, `ES512`), no longer always `ES256`.

### Model Context Protocol (MCP)
{: .new data-area="operations"}

- {: .new data-area="oidc"} The [MCP server](../installation/Admin-MCP-Server.html) reports the audience and allowed
  resources of OAuth and OpenID Connect clients, and the new `checkOidcClientResource` tool tells whether a client may
  request a resource, which allowed expression it matches or why it would be refused, and the audience of the token.
- {: .new data-area="oidc"} The [MCP server](../installation/Admin-MCP-Server.html#oauth-access-tokens) accepts OAuth access
  tokens issued by CAS, alongside Basic authentication. It publishes RFC 9728 protected resource metadata that names CAS as the
  authorization server, challenges unauthenticated clients with both `Bearer` and `Basic`, and accepts a token only when it was
  issued for the MCP endpoint with the `mcp:read` scope to an application that is still allowed. The `MCP_ADMIN` role comes from
  the principal attributes listed in `cas.mcp.oauth.required-attributes`{: .cas-setting}, resolved for the person when the token
  is used rather than taken from the attributes released to the client; they match nobody by default, and the
  audit record of a call names the OAuth client. The `AI.mcp-oauth` feature toggle turns it off.
- {: .new data-area="oidc"} The [MCP server](../installation/Admin-MCP-Server.html#oauth-access-tokens) accepts
  sender-constrained access tokens, which it used to refuse: a DPoP-bound token with a DPoP proof of each request (RFC 9449),
  checked as at the other CAS protected resources, nonce included, and a certificate-bound token over a mutual TLS connection
  that presents its certificate (RFC 8705). Challenges follow the scheme the token was presented with, and the protected resource
  metadata lists the algorithms accepted for DPoP proofs.
- {: .new data-area="operations"} The [MCP server](../installation/Admin-MCP-Server.html#tools-that-change-cas) can offer
  tools that change CAS: end the single sign-on sessions of a person with single logout, release throttled logins, turn an
  application on or off, change a log level, revoke OAuth tokens and consent decisions, and remove trusted devices,
  one-time password devices and WebAuthn devices. They are turned off by default, are turned on with the `AI.mcp-write`
  feature toggle, and require the new `MCP_OPERATOR` role. With an OAuth access token, that role also requires the
  `mcp:write` scope and the principal attributes listed in `cas.mcp.oauth.operator-required-attributes`{: .cas-setting},
  which match nobody by default. When such a person calls one of these tools with a token that lacks `mcp:write`, the
  request is refused with `403 insufficient_scope` naming the scope, so MCP clients ask for it and try again.
- {: .fixed data-area="operations"} The [MCP server](../installation/Admin-MCP-Server.html#transport) answers requests to
  open a stream of server-initiated messages with `405 Method Not Allowed`, as the Streamable HTTP transport allows. Such
  requests used to stay open without a response status, so clients that wait for it before finishing initialization,
  such as Antigravity, never connected. Messages the transport refuses, such as a request without a session, are answered
  with a JSON-RPC error response instead of the serialized server exception and its stack trace.
- {: .new data-area="operations"} The [MCP server](../installation/Admin-MCP-Server.html#tools) gains tools to explain
  ticket and token expiration, describe the login webflow, preview the ticket validation response an application receives,
  geolocate addresses and list group memberships, and, when the features are included, to list OAuth tokens, read and compare
  [service history](../services/Configuring-Service-Version-History.html), report password management status, inspect client
  certificates, decode JWT service tickets, check Heimdall authorization, resolve OpenID Federation trust chains and list
  verifiable credentials. [Tools that change CAS](../installation/Admin-MCP-Server.html#tools-that-change-cas) can now also
  rotate client secrets with a grace period, save service definitions while keeping redacted secrets, refresh SAML2 service
  provider metadata, unlock accounts and send test notifications to a person's own email or phone.
- {: .new data-area="operations"} [Tools that change CAS](../installation/Admin-MCP-Server.html#confirmation) ask the person
  at the MCP client to confirm each call through elicitation before they run, and do nothing when the person declines;
  such calls are audited as `MCP_TOOL_CALL_NOT_CONFIRMED`. Clients without elicitation keep working, with a warning.
  The MCP server also offers [prompts](../installation/Admin-MCP-Server.html#prompts) to diagnose a failed login, onboard a
  SAML2 service provider and audit an OpenID Connect client. Ending sessions and refreshing SAML2 metadata
  report their progress to clients that ask for it.
- {: .fixed data-area="operations"} With the [MCP server](../installation/Admin-MCP-Server.html) included, HTTP Basic
  authentication applies to the MCP endpoint only, so OAuth and OpenID Connect clients that authenticate to the token
  endpoint with HTTP Basic are no longer refused there.

### Attribute Release
{: .fixed data-area="attributes"}

- {: .fixed data-area="attributes"} The [pattern matching attribute release policy](../integration/Attribute-Release-Policy-PatternMatching.html)
  no longer releases the transformation template itself for values that do not match the pattern; such values are dropped, and
  the attribute is not released when none of its values match, as the inline Groovy transformation already did.
- {: .fixed data-area="attributes"} The [return linked attribute release policy](../integration/Attribute-Release-Policy-ReturnLinked.html)
  releases the values of the first linked attribute that has a value, as documented; it used to release the last one.
- {: .new data-area="saml"} [SAML2 attribute release policies](../installation/Configuring-SAML2-Attribute-Release.html) that
  match metadata entity attributes, entity categories included (InCommon and REFEDS Research and Scholarship, anonymous,
  pseudonymous and personalized access), accept entity id patterns: a service provider whose metadata does not carry the
  entity attribute still receives the attributes when its entity id matches one of them. The Palantir service wizard
  can edit these patterns.

### Authentication and Session Security
{: .changed data-area="authentication"}

- {: .fixed data-area="authentication"} `ALLOW` and `DENY` work as the expired CRL policy of
  [X.509 authentication](../authentication/X509-Authentication-CRL.html) (`cas.authn.x509.crl-expired-policy`{: .cas-setting},
  `cas.authn.x509.crl-resource-expired-policy`{: .cas-setting}); `ALLOW` used to refuse the login.
- {: .changed data-area="authentication"} [WS-Federation delegated authentication](../integration/ADFS-Integration.html)
  sends `wreply` (the CAS login URL), URL-encodes its request parameters, reads typed SAML 1.1 attribute values and accepts
  WS-Trust 1.3 token responses, so it works against identity providers built on Apache CXF, including CAS.
- {: .fixed data-area="protocols"} The [WS-Federation identity provider](../protocol/WS-Federation-Protocol.html) refuses a
  sign-in request without `wreply` with an error page instead of failing with an internal error.
- {: .action data-area="general"} The [SAML2 identity provider](../authentication/Configuring-SAML2-Authentication.html),
  [OAuth/OpenID Connect](../authentication/OAuth-Authentication.html), [UMA](../protocol/OAuth-UMA-Protocol.html),
  [Heimdall](../authorization/Heimdall-Authorization-Overview.html), [JWT authentication](../authentication/JWT-Authentication.html)
  and [Duo Security](../mfa/DuoSecurity-Authentication.html) no longer depend on pac4j, which remains only in
  [delegated authentication](../integration/Delegate-Authentication.html) and the features that hand off to it, such as
  [passwordless authentication](../authentication/Passwordless-Authentication.html) and
  [ADFS integration](../integration/ADFS-Integration.html). They are built on Spring Security and CAS
  components and keep their session state in a CAS session store, in the http session, in browser storage or in the
  ticket registry as configured. Customizations, Groovy scripts and session store beans that use pac4j types must be
  updated, and authentication handler names recorded in audit logs no longer carry pac4j class names. OAuth/OpenID Connect
  sign-ins and pushed authorization requests that are under way during the upgrade must start again. SAML2 requests passed
  on to [SAML2 identity providers](../integration/Delegate-Authentication-SAML2.html) keep their forced and passive
  authentication, authentication contexts and scoping.
- {: .action data-area="authentication"} [JWT authentication](../authentication/JWT-Authentication.html) takes the subject
  of a token as the principal as it is, and every other claim as an attribute. Tokens built with pac4j, whose subject
  carries a profile type such as `org.pac4j.core.profile.CommonProfile#casuser`, now sign in as that whole subject and
  must be issued again with a plain one. A service without a signing secret no longer accepts any token. The `tokenAuth`
  actuator endpoint no longer issues tokens: it validates one and answers the principal and the identifier, name and
  service id of the service, never its properties or secrets.
- {: .changed data-area="general"} When the [SAML2 identity provider](../authentication/Configuring-SAML2-Authentication.html)
  or [Duo Security](../mfa/DuoSecurity-Authentication.html#session-storage) keep their session state in browser storage,
  the browser receives only the state of that flow rather than every attribute of the http session, and the state
  expires with the lifetime of transient session tickets (`cas.ticket.tst.time-to-kill-in-seconds`{: .cas-setting}).
  A state that has expired or belongs to another flow restores nothing; sign-ins under way during the upgrade must
  start again.
- {: .fixed data-area="general"} Signing and encryption of values such as tokens and cookies now report a failure to
  sign, verify or encrypt a value instead of continuing without that step. A JSON web key that carries only a public
  key can now be used as a signing key to verify signatures produced elsewhere.
- {: .fixed data-area="general"} CSRF protection is configured once for all modules, so OpenID Connect and
  [WebAuthn](../mfa/FIDO2-WebAuthn-Authentication.html) no longer override each other's settings, and the
  [backchannel authentication](../authentication/OIDC-Authentication-CIBA.html) verification page is now protected.
  A custom CSRF token repository is defined once, as the `casCsrfTokenRepository` bean.
- {: .new data-area="mfa"} Palantir lists the multifactor authentication providers by rank beside the selected
  provider's key facts and settings: each setting once, with the value that takes effect, its source, its description
  and whether it keeps its default, grouped and filterable, with secrets hidden. Duo Security providers show whether Duo
  answers, from the Duo ping endpoint, and look a user up in Duo to see their status, account, devices and groups,
  create bypass codes or change the account's status, name and email address. Updating a Duo account through the
  Duo Admin API endpoint now changes its name and email address too, not only its status, and Duo's last login and
  creation dates are read as the seconds Duo reports rather than as milliseconds.
- {: .new data-area="mfa"} The actuator endpoints of the [Google Authenticator](../mfa/GoogleAuthenticator-Authentication.html),
  [WebAuthn](../mfa/FIDO2-WebAuthn-Authentication-Registration.html) and [YubiKey](../mfa/YubiKey-Authentication.html)
  repositories import the zip their export writes, so registrations move between servers or repositories, and report
  how many records they hold and for how many users without returning the records. An import reports how many records
  the repository accepted and how many it refused, refuses an archive none of whose records could be stored, and limits
  how large an archive may grow once decompressed. The WebAuthn endpoint can also list
  and remove every registration, and the YubiKey endpoint imports an exported account as it is, which before needed a
  one-time password from the device. Palantir's multifactor section offers export, import and removal of every record
  for each of these repositories.
- {: .fixed data-area="mfa"} [Google Authenticator](../mfa/GoogleAuthenticator-Authentication.html) scratch codes are
  compared by their exact value, and a stored scratch code that cannot be decrypted is ignored instead of being used as
  it was stored. With scratch codes encrypted (`cas.authn.mfa.gauth.core.scratch-codes.encryption.key`{: .cas-setting}),
  the [REST registration store](../mfa/GoogleAuthenticator-Authentication-Registration-Rest.html) no longer loses
  precision when reading them back. Scratch codes that can no longer be decrypted, such as codes stored under another
  key, stop working; users can generate new ones from the account profile.
- {: .fixed data-area="authentication"} A login request that carries both `renew` and `gateway` now shows the login form,
  as the [CAS protocol](../protocol/CAS-Protocol-Specification.html) recommends, instead of returning to the application
  without a ticket. When renewed authentication is turned off with `cas.sso.renew-authn-enabled`{: .cas-setting}, the
  `gateway` parameter is honored as before.
- {: .new data-area="authentication"} The `throttles` actuator endpoint of
  [authentication throttling](../authentication/Configuring-Authentication-Throttling-Failure.html) can return only the
  throttled records of one username, matched regardless of case, instead of every record. Palantir's throttles page
  uses it to show the attempts of one username, and its consent and audit pages likewise show the consent decisions
  and the audit records of one username.
- {: .fixed data-area="authentication"} Setting `cas.authn.x509.crl-unavailable-policy`{: .cas-setting} or
  `cas.authn.x509.crl-resource-unavailable-policy`{: .cas-setting} to `THRESHOLD`, which only applies to expired CRLs, now
  applies `DENY` with a warning instead of failing the login with an error.
- {: .fixed data-area="protocols"} [WS-Federation](../protocol/WS-Federation-Protocol.html) relying parties without `appliesTo`
  receive tokens for their realm, as documented, and claim values that contain `&` or `<` reach them intact; the issued
  token is no longer HTML-unescaped.
- {: .fixed data-area="authentication"} [WS-Federation delegated authentication](../integration/ADFS-Integration.html) restores the
  theme, locale and `method` saved before the redirect to the identity provider, and rejects a token that cannot be parsed,
  that has no audience, issuer or `NotOnOrAfter` condition, or whose `NotBefore` has not yet been reached, instead of failing
  with an error or accepting a token that is not valid yet.
- {: .fixed data-area="authentication"} [Surrogate authentication](../authentication/Surrogate-Authentication.html) SMS and email
  notifications are sent when multitenancy is not in use.
- {: .fixed data-area="tickets"} Security: with [multitenancy](../multitenancy/Multitenancy-Overview.html#tenant-isolation),
  a single sign-on session of one tenant could obtain service tickets that another tenant accepted, by replaying its
  cookie or through the REST API with a tenant header. Tickets now stay in the tenant that issued them: single sign-on,
  service and proxy tickets and ticket validation are refused across tenants, a tenant header that names another tenant
  than the URL is refused, and the proxy endpoint is also available under the tenant URL.
- {: .fixed data-area="operations"} Security: the [multitenancy](../multitenancy/Multitenancy-Overview.html#actuator-endpoints)
  endpoint no longer shows the passwords, keys and other secrets of tenant definitions; it shows `******` in their place,
  and a definition posted back with `******` keeps the stored value. Adding, changing or removing a tenant no longer
  writes the decrypted values of encrypted settings back to the tenant definitions in plain text, and fails rather than
  overwriting tenant definitions that cannot be read.
- {: .fixed data-area="authentication"} With [multitenancy](../multitenancy/Multitenancy-Tenant-Properties.html), a tenant
  that sets cookie or session settings without keys of its own keeps using the keys CAS uses outside of any tenant; it used
  to get new, random keys on every request, so its single sign-on cookie and webflow state could not be read back.
  Tenant lookups made while the tenant definitions reload no longer find an empty or partial list.
- {: .fixed data-area="mfa"} Security: with [multitenancy](../multitenancy/Multitenancy-Overview.html#tenant-isolation),
  Google Authenticator devices and consent decisions stay in the tenant they were registered or made in, even when tenants
  share their storage. A device of one tenant no longer answers multifactor authentication at another tenant, and is no
  longer listed or managed there; a consent decision made in one tenant no longer applies in another, and consenting in a
  second tenant no longer moves the first tenant's decision. A login in progress at one tenant can no longer be continued
  at another tenant, and [tenant ids](../multitenancy/Multitenancy-Tenant-Registration.html) that are not made of letters,
  digits, dots, dashes and underscores are refused.
- {: .fixed data-area="mfa"} Security: when a user picks one of their [Google Authenticator](../mfa/GoogleAuthenticator-Authentication.html)
  devices to log in with, CAS accepts only a device it offered to that user; any other device id, such as one of another
  user's devices, is refused and the device list is shown again, where it used to show that device on the login page.
- {: .fixed data-area="authentication"} With [multitenancy](../multitenancy/Multitenancy-Performance.html), authentication
  handlers built for a tenant, such as LDAP handlers with their connection pools, are closed once the request completes;
  service ticket validation and other requests that only looked them up used to leave them open.

### SAML2
{: .changed data-area="saml"}

- {: .action data-area="saml"} The SAML2 identity provider honors the NameID format requested by the `NameIDPolicy` of an
  authentication request when the service provider supports it, and answers `InvalidNameIDPolicy` when it does not; a service's
  `requiredNameIdFormat` still takes precedence.
- {: .action data-area="saml"} When [signing](../installation/Configuring-SAML2-Security.html) is required but the allowed and
  blocked algorithm settings leave no usable algorithm, digest method and credential, CAS refuses with an error instead of
  sending the response, assertion or logout message unsigned.
- {: .fixed data-area="saml"} `validateMetadataCertificates` now applies to
  [metadata aggregates](../installation/SAML2-ServiceProvider-Metadata-Filtering.html): entities with expired or invalid
  certificates are removed while the others stay usable, and the check runs after metadata signature validation.
- {: .fixed data-area="saml"} The [ECP profile](../authentication/Configuring-SAML2-Authentication.html) answers a
  successful login with the SAML2 response in the SOAP envelope again, instead of a SOAP fault.
- {: .fixed data-area="saml"} [Back-channel SAML2 logout](../installation/Configuring-SAML2-Logout.html) with the SOAP binding
  sends the SOAP envelope as the body of the request, instead of a URL-encoded copy of it.
- {: .fixed data-area="saml"} A `nameIdQualifier` or `serviceProviderNameIdQualifier` set to `none` on a
  [SAML2 service](../services/SAML2-Service-Management.html) leaves that qualifier out of the NameID, as documented, instead of
  sending the value `none`.
- {: .fixed data-area="saml"} The [attribute query profile](../installation/Configuring-SAML2-AttributeQuery.html) releases
  the attributes its release policy allows; the policy could not find the metadata of the service provider for a query
  and released none of them.
- {: .action data-area="authentication"} For [unsolicited SSO](../authentication/Configuring-SAML2-Authentication-Unsolicited.html),
  the SAML2 identity provider no longer signs the authentication request it builds itself, nor checks it for a signature,
  and the `signUnsolicitedAuthnRequest` setting of SAML2 service definitions is removed. Unsolicited SSO also works when
  the session state is kept in browser storage. [Delegated authentication](../integration/Delegate-Authentication-SAML2.html)
  no longer reloads the metadata of a SAML2 identity provider for each request.
- {: .fixed data-area="saml"} [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html#metadata-caching--resolution)
  that cannot be resolved is no longer retried with one-second pauses during the request, and a failure to load it is
  remembered for `cas.authn.saml-idp.metadata.core.failure-cache-expiration`{: .cas-setting} instead of contacting the
  metadata source on every request. Metadata query servers keep one backup per entity, so an entity no longer falls back
  onto the metadata of another, and metadata stores such as JPA or MongoDB are cached per entity, so providers that share
  a service definition no longer evict each other's metadata. Changes to the metadata settings of a service definition take
  effect on the next request on every node, and checking whether the JPA metadata store is available no longer opens a
  new connection pool each time.
- {: .fixed data-area="saml"} [SAML2 identity provider metadata](../installation/Configuring-SAML2-DynamicMetadata.html),
  keys and certificates are fetched again from their storage once `cas.authn.saml-idp.metadata.core.cache-expiration`{: .cas-setting}
  has passed, even while in constant use, so a key rotation in a shared metadata store reaches every node.
- {: .changed data-area="saml"} [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html#default)
  downloaded over HTTP or from a [metadata query server](../installation/Configuring-SAML2-DynamicMetadata-MDQ.html) is
  fetched with conditional requests, and an unchanged document is no longer downloaded again. Comma-separated locations
  are all tried before the metadata backup file is used, and a failed load names every location and the reason it failed,
  in the logs and in the answer of the cached metadata endpoint. Validators are kept in a file next to the backup instead
  of an extended file attribute, which many file systems do not support.
- {: .changed data-area="saml"} Service provider metadata kept in [Amazon S3](../installation/Configuring-SAML2-DynamicMetadata-AmazonS3.html)
  is no longer downloaded in full to find one provider: only matching documents are fetched, and buckets with more than
  1000 documents are read completely. Metadata kept in [Git](../installation/Configuring-SAML2-DynamicMetadata-Git.html)
  pulls the repository at most once per `cas.authn.saml-idp.metadata.git.schedule.repeat-interval`{: .cas-setting} instead
  of on every load. The metadata health indicator checks each metadata source once per run rather than once per service.
- {: .changed data-area="saml"} [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html#metadata-caching--resolution)
  read from files, directories or the JSON metadata file is loaded again once a file changes, checked at most once per
  `cas.authn.saml-idp.metadata.file-system.change-detection-interval`{: .cas-setting}. The cached metadata endpoint lists
  statistics and entries of the metadata cache, including the failures it remembers, and reports whether each entity is
  still valid; the cache statistics are also published as metrics. A metadata backup file that its source has not confirmed
  for longer than `cas.authn.saml-idp.metadata.http.metadata-backup-max-age`{: .cas-setting} is logged as an error when
  used and flagged by the metadata health indicator. Metadata criteria patterns are compiled once per load, metadata
  signature certificates are downloaded once per load, and downloaded metadata is no longer copied as text.
- {: .changed data-area="saml"} [Cached SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html#metadata-caching--resolution)
  is loaded again once its `validUntil` passes, and a `cacheDuration` declared by the metadata is kept between
  `cas.authn.saml-idp.metadata.core.minimum-cache-duration`{: .cas-setting} and
  `cas.authn.saml-idp.metadata.core.maximum-cache-duration`{: .cas-setting}. A request for an entity that an aggregate
  does not hold no longer walks every entity of the aggregate. Metadata resolvers returned by
  [Groovy scripts](../installation/Configuring-SAML2-DynamicMetadata-Groovy.html) that run background tasks are destroyed
  once no longer used. Metadata kept in [Redis](../installation/Configuring-SAML2-DynamicMetadata-Redis.html) is indexed by
  entity, so a service provider is found without scanning every key. A [metadata query](../installation/Configuring-SAML2-DynamicMetadata-MDQ.html)
  location given as an expression, or as one of several comma-separated locations, is cached per entity like any other.
- {: .fixed data-area="saml"} [SAML2 identity provider metadata](../installation/Configuring-SAML2-DynamicMetadata.html)
  is cached once for all services that have no metadata of their own, instead of once per service, so deployments with
  many SAML2 services no longer read identity provider metadata from its storage on every response.
- {: .changed data-area="saml"} [SAML2 identity provider metadata](../installation/Configuring-SAML2-DynamicMetadata.html)
  is served as `application/samlmetadata+xml` when asked for, carries an `ETag`, and answers `304 Not Modified` to a
  client that already holds it.
- {: .fixed data-area="saml"} A signed [SAML2 attribute query](../installation/Configuring-SAML2-AttributeQuery.html) is
  answered with the SOAP response alone. The identity provider also wrote the POST-binding form of the response before
  it, so the service provider received an HTML page and the SOAP response could not be sent.
- {: .fixed data-area="saml"} [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html) downloaded
  from a URL or an MDQ server that cannot be parsed, or that its filters refuse, no longer replaces the metadata backup file,
  so CAS keeps falling back onto the last copy it trusted.
- {: .changed data-area="saml"} Stores of [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html),
  such as MongoDB, Redis, DynamoDB or Amazon S3, are listed by the metadata endpoint under names meant for people, such as
  `Amazon S3` or `Relational Database`, rather than their class names, which the endpoint still accepts.
- {: .changed data-area="saml"} The [SAML2 identity provider](../authentication/Configuring-SAML2-Authentication.html#response-bindings)
  decides the binding of its response once, when the authentication request arrives, and refuses a request that asks
  for a binding it cannot deliver, such as `HTTP-Redirect`, or for a binding without an assertion consumer service in the
  service provider metadata. Such a request used to pass validation, send the user through the login, and then fail
  at the callback because the response was always delivered with `HTTP-POST`, with an error that named no binding.

### Authentication Interrupts
{: .changed data-area="ui"}

- {: .action data-area="ui"} [Interrupt inquirers](../webflow/Webflow-Customization-Interrupt-Custom.html) no longer receive
  the Spring Webflow request context, so they can be asked outside the login flow. Custom inquirers must drop that
  parameter, and [Groovy interrupt scripts](../webflow/Webflow-Customization-Interrupt-Groovy.html) now receive the logger
  as their fifth argument: scripts that read the sixth argument or destructure six arguments must be updated. The REST
  strategy still passes the language preferences of the current request along to the interrupt endpoint.
- {: .new data-area="ui"} The new `interrupts` [actuator endpoint](../webflow/Webflow-Customization-Interrupt.html#actuator-endpoints)
  determines the interrupt payload produced for a user, optionally signing in to an application: it asks every
  interrupt strategy in order and reports what each one produced, or why it failed, along with the interrupt the login
  flow would present.

### User Interface
{: .fixed data-area="ui"}

- {: .fixed data-area="ui"} When password management is turned off, the login page no longer links to `https://pwd.example.org`; the
  address of an external password recovery page is set with the `cas.pm-links.forgot-password.url` theme property, and
  nothing is shown when it is blank.
- {: .fixed data-area="ui"} [Palantir](../installation/Admin-Dashboard.html) shows values that come from requests, such as
  usernames, browser user agents, device names, attribute values and configuration values, as text in its tables and
  dialogs; they were inserted as markup. Palantir also no longer signs out when the server briefly answers with an
  error, as while it restarts, and notices an expired session again.
- {: .fixed data-area="ui"} Date fields in the [Palantir](../installation/Admin-Dashboard.html) service wizard open a calendar to
  pick from: the expiration date, client secret expiration dates, and the start and end of a time-based access strategy, which
  take the start and the end of the picked day. Values of the access strategy types (remote, HTTP request, time-based and
  others) and of the proxy and token exchange policies now reach the generated definition; they used to be left out.
- {: .fixed data-area="ui"} Generated passwords on the password update form and client secrets generated in Palantir use the
  browser's cryptographic random number generator. WebAuthn no longer shows the session token after authentication, and the
  account unlock page only blocks the context menu on the captcha.
- {: .fixed data-area="ui"} Browser storage pages show their error panel when progress display is turned off, instead of leaving a
  blank page.
- {: .fixed data-area="ui"} Labels and messages that were written in English inside templates and scripts (generic success page,
  logout confirmation, error pages, QR code login, WebAuthn progress, attribute consent, interrupts, delegated profile
  selection, impersonation, device code approval, account profile and sign-up dialogs) now come from message bundles.
- {: .fixed data-area="ui"} Turning on CAS login for [Palantir](../installation/Admin-Dashboard.html) no longer sends other
  protected endpoints, such as actuator endpoints and the [MCP server](../installation/Admin-MCP-Server.html), to the CAS
  login page; they challenge for their own credentials again, as API clients expect, and only Palantir redirects to CAS.

### Multifactor Authentication
{: .changed data-area="mfa"}

- {: .action data-area="mfa"} The [device fingerprint](../mfa/Multifactor-TrustedDevice-Authentication-DeviceFingerprint.html)
  of trusted devices includes the client IP address by default, as documented; it was only used when
  `cas.authn.mfa.trusted.device-fingerprint.client-ip.enabled`{: .cas-setting} was set explicitly. Devices trusted before the
  upgrade are asked for multifactor authentication once more; set that setting to `false` to keep the previous fingerprint.
- {: .fixed data-area="mfa"} The [browser fingerprint](../mfa/Multifactor-TrustedDevice-Authentication-DeviceFingerprint.html)
  that the login form collects is kept for the rest of the multifactor flow, so a device trusted while that fingerprint is
  part of the device fingerprint is recognized at the next login.
- {: .fixed data-area="mfa"} The Google Authenticator registration QR code includes `digits` and `period` when
  `cas.authn.mfa.gauth.core.code-digits`{: .cas-setting} or `cas.authn.mfa.gauth.core.time-step-size`{: .cas-setting} differ
  from the defaults, so authenticator apps generate codes CAS accepts.
- {: .new data-area="mfa"} [Principal attribute triggers per application](../mfa/Configuring-Multifactor-Authentication-Triggers-PrincipalAttribute-PerApplication.html#provider-selection-mappings)
  can map each multifactor provider to a pattern for the attribute values, so the service definition alone decides which
  provider a user is sent to; [Palantir](../installation/Admin-Dashboard.html) can edit these mappings.
- {: .changed data-area="mfa"} [Custom multifactor authentication triggers](../mfa/Configuring-Multifactor-Authentication-Triggers-Custom.html#register-triggers)
  register their event resolvers by tagging the resolver bean with an annotation; CAS collects tagged resolvers on its own, and
  resolvers no longer add themselves to the initial authentication event resolver. Custom resolvers, and beans that override a
  built-in trigger resolver, must carry the annotation.
- {: .fixed data-area="mfa"} [YubiKey accounts kept in a JSON file](../mfa/YubiKey-Authentication-Registration-JSON.html)
  are written to a temporary file that then replaces the JSON file in one step, so a failed or concurrent write no longer
  leaves a truncated file behind that stops CAS from starting; removing a single device no longer fails a change made
  at the same time.
- {: .changed data-area="mfa"} The `browser` component of [trusted device fingerprints](../mfa/Multifactor-TrustedDevice-Authentication-DeviceFingerprint.html)
  has its own settings with a default order of `5`, after geolocation, instead of sharing the geolocation settings.
- {: .fixed data-area="mfa"} [Simple multifactor authentication](../mfa/Simple-Multifactor-Authentication.html) sends the
  token to every phone number the user selects, and SMS messages sent by CAS reach every phone number of the recipient,
  where they used to stop at the first number the message was sent to.

### Documentation
{: .changed data-area="docs"}

- {: .changed data-area="docs"} The [SPNEGO](../authentication/SPNEGO-Authentication.html) settings explain that
  `cas.authn.spnego.properties[0].jcifs-service-password`{: .cas-setting} is only used when
  `cas.authn.spnego.system.use-subject-creds-only`{: .cas-setting} is `true` (otherwise the service keys come from a keytab),
  and that setting both the Kerberos KDC and realm makes the JDK ignore the Kerberos configuration file.
- {: .changed data-area="docs"} [SAML2 service provider metadata](../installation/SAML2-ServiceProvider-Metadata.html#metadata-caching--resolution)
  explains `cas.authn.saml-idp.metadata.core.require-valid-metadata`{: .cas-setting}: a service provider whose own metadata
  entry has passed its `validUntil` is always refused, and the setting decides whether metadata that has otherwise
  expired, such as an aggregate, is still used.
- {: .fixed data-area="docs"} Setting lists show default values in full instead of cutting them off; where a list is narrow, the
  value moves to a second row under the setting name. Each setting in the configuration catalog also has a *Copy link* button.
- {: .new data-area="docs"} Every page of the documentation has a Markdown copy at the same address ending in `.md`, which
  the page toolbar copies to the clipboard, and each version publishes an `llms.txt` index of its pages for AI assistants
  and other tools.
- {: .new data-area="docs"} The new [Configuration Properties Changes](../configuration/Configuration-Properties-Changes.html) page lists the
  CAS settings added, removed, replaced or given a new default since the previous version, generated from the configuration
  catalogs and also published as JSON.
- {: .fixed data-area="docs"} Pages updated for Spring Boot 4.2 and Spring Cloud 2026.0 list the settings that apply today:
  the [metrics storage](../monitoring/Configuring-Metrics-Storage.html) options, the MongoDb and Redis
  [server-side sessions](../webflow/Webflow-Customization-Sessions-ServerSide.html), the
  [embedded servlet container](../installation/Configuring-Servlet-Container-Embedded.html), the Kafka
  [configuration bus](../configuration/Configuration-Management-Clustered-Kafka.html) and
  [configuration encryption](../configuration/Configuration-Properties-Security-SpringCloud.html) used to show only renamed or
  removed settings. The [Vault](../configuration/Configuration-Server-Management-SpringCloud-HashiCorpVault.html) page covers
  AppRole authentication and the key-value backend instead of the AppId method and the generic backend, which Vault and
  Spring Cloud Vault no longer offer.
- {: .fixed data-area="docs"} Setting lists leave out third-party settings that Spring has removed and lists only so that
  their use can be reported; the settings search still finds them, with their replacement where there is one.

## Other Stuff

- {: .fixed data-area="authentication"} Devices authorized for [QR code authentication](../authentication/QRCode-Authentication.html)
  and kept in a JSON file are no longer lost when several devices are authorized at the same time; a change could
  overwrite another one made a moment earlier, and the device then stopped being recognized.

- {: .changed data-area="operations"} With [multitenancy](../multitenancy/Multitenancy-Performance.html#what-cas-keeps-per-tenant),
  the host name that routes requests to a tenant, the message bundles of a tenant and the keys a tenant uses for its cookies
  are built once for each tenant definition, where they used to be built again for every request or message.

- {: .fixed data-area="services"} A [chained consent policy](../integration/Attribute-Release-Consent.html) can be
  given in an application's definition, and the policies it lists are read with it.

- {: .fixed data-area="mfa"} Importing a YubiKey account into a [MongoDb repository](../mfa/YubiKey-Authentication-Registration-MongoDb.html)
  no longer replaces another user's account that happens to have the same identifier; the imported account gets an
  identifier of its own.
- {: .fixed data-area="services"} With applications [defined in memory](../services/InMemory-Service-Management.html),
  deleting every application no longer fails, and deleting an application removes it even when the definition given
  differs from the stored one, where it used to report success and keep it.
- {: .fixed data-area="ui"} Rotating and revoking the OpenID Connect keys in [Palantir](../installation/Admin-Dashboard.html)
  work again; declining to revoke the keys no longer revokes them, and a key a client registered can be removed again.
  OAuth and OpenID Connect applications can also rotate their client secrets from their menu.
- {: .fixed data-area="ui"} [Palantir](../installation/Admin-Dashboard.html)'s application wizard offers only the
  access strategies this deployment carries, keeps the order of a default access strategy it leaves out when going back to
  the JSON editor, and keeps numbers and booleans in the maps it edits, such as a policy's context. Multifactor settings
  are found for providers given an id of their own, and the credential repositories are read once when the page opens.

- {: .fixed data-area="services"} When CAS runs as an executable web application, the initial load of
  [registered services](../services/Service-Management.html) after startup no longer fails intermittently with a
  `Zip file closed` error; it now starts once the application is ready, after Spring Boot has cleared its class loader caches.
- {: .fixed data-area="mfa"} When CAS adds the user index to an existing DynamoDb table of
  [Google Authenticator devices](../mfa/GoogleAuthenticator-Authentication-Registration-DynamoDb.html), it waits until the
  index is built before using it, so device lookups no longer fail while DynamoDb fills the index from existing devices.
- {: .fixed data-area="operations"} [Encrypted settings](../configuration/Configuration-Properties-Security-CAS.html) kept
  in dynamic configuration sources, such as MongoDb, JDBC or REST, are decrypted when CAS applies its configuration, at
  startup and after a refresh; they used to be applied as they were stored, still encrypted. The `casConfig` endpoint
  answers a bad request when a value cannot be encrypted or decrypted, where it used to answer with an empty value, and
  a value that cannot be encrypted is no longer written to the logs in plain text.
- {: .fixed data-area="operations"} The [etcd configuration source](../configuration/Configuration-Server-Management-SpringCloud-Etcd.html)
  keeps working after a refresh: it keeps the values it read and opens its own client for each refresh or update, where
  the shared client used to be closed with the bootstrap context after the first refresh. Clients come from the
  `etcdClientFactory` bean, which a deployment can override to add credentials or TLS.

{% include release-footer.html %}
