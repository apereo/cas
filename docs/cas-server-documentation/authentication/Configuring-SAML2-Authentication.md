---
layout: default
title: CAS - SAML2 Authentication
category: Protocols
---
{% include variables.html %}

# SAML2 Authentication

CAS can act as a SAML2 identity provider accepting authentication requests and producing SAML assertions.

If you intend to allow CAS to delegate authentication to an external SAML2 identity provider, you need to [review this guide](../integration/Delegate-Authentication.html).

<div class="alert alert-info">:information_source: <strong>SAML Specification</strong><p>This document solely focuses on what one might do to turn on SAML2 
support inside CAS. It is not to describe/explain the numerous characteristics of the SAML2 protocol itself.</p></div>

## Federation Interop Evaluation

The CAS project strives to conform to the [SAML V2.0 Implementation Profile for Federation Interoperability](https://kantarainitiative.github.io/SAMLprofiles/fedinterop.html). An 
evaluation of the requirements against the current CAS release is available [here](https://docs.google.com/spreadsheets/d/1NYN5n6AaNxz0UxwkzIDuXMYL1JUKNZZlSzLZEDUw4Aw/edit?usp=sharing). It 
is recommended that you view, evaluate and comment on functionality that is currently either absent or marked questionable where verification is needed.

## SAML Endpoints

The following CAS endpoints respond to supported SAML2 profiles:

- `/idp/error`
- `/idp/profile/SAML2/Redirect/SSO`
- `/idp/profile/SAML2/POST/SSO`
- `/idp/profile/SAML2/POST-SimpleSign/SSO`
- `/idp/profile/SAML2/Unsolicited/SSO`
- `/idp/profile/SAML2/SOAP/ECP`
- `/idp/profile/SAML2/SOAP/AttributeQuery`
- `/idp/profile/SAML1/SOAP/ArtifactResolution`

### Response Bindings

The binding of the SAML2 response is decided when the authentication request arrives. It is the `ProtocolBinding`
named by the request, or `HTTP-POST` when the request names none. For web browser SSO, CAS delivers responses with
`HTTP-POST`, `HTTP-POST-SimpleSign` or `HTTP-Artifact`; the ECP profile answers with `PAOS`. A request that asks for
any other binding, such as `HTTP-Redirect`, or for a binding that the service provider metadata lists no
`AssertionConsumerService` for, is refused before the user is asked to log in, and the error names the service provider,
the requested binding and the bindings CAS supports. The SAML2 web browser SSO profile delivers the response with
`HTTP-POST` or `HTTP-Artifact`, and `HTTP-POST-SimpleSign` is a variant of `HTTP-POST`; `HTTP-Redirect` is not a
response binding, so a service provider that asks for it must correct its metadata and its authentication request.

## Metadata Management

Handling and storing SAML2 identity provider or service provider metadata 
can be done in a few ways. To learn more, please [review this guide](../installation/Configuring-SAML2-DynamicMetadata.html).

## Configuration

Support is enabled by including the following dependency in the WAR overlay:

{% include_cached casmodule.html group="org.apereo.cas" module="cas-server-support-saml-idp" %}

You may also need to declare the following repository in
your CAS overlay to be able to resolve dependencies:

```groovy
repositories {
    maven { 
        mavenContent { releasesOnly() }
        url "https://build.shibboleth.net/maven/releases/" 
    }
}
```

{% include_cached casproperties.html properties="cas.authn.saml-idp.core" %}

### Actuator Endpoints

The following endpoints are provided by CAS:

{% include_cached actuators.html endpoints="samlPostProfileResponse" %}

### SAML Services

Please [see this guide](../services/SAML2-Service-Management.html) to learn more 
about how to configure SAML2 service providers.

### Security Configuration

Please [see this guide](../installation/Configuring-SAML2-Security.html) to learn more
about how to configure SAML2 security configuration.
 
### Logout & SLO

Please [see this guide](../installation/Configuring-SAML2-Logout.html) to learn more
about how to configure SAML2 logout operations and settings.

### Attribute Release

Attribute filtering and release policies are defined per SAML service. See [this guide](../installation/Configuring-SAML2-Attribute-Release.html) for more info.

### Name ID Selection

Please [see this guide](../installation/Configuring-SAML2-NameID.html) to learn more
about how to configure SAML2 security configuration.
  
## Unsolicited SSO

Please see [this guide](../authentication/Configuring-SAML2-Authentication-Unsolicited.html) for more details.

## Attribute Queries

Please see [this guide](../installation/Configuring-SAML2-AttributeQuery.html) for more details.

## Client Libraries

For Java-based applications, the following frameworks may be used to integrate your application with CAS acting as a SAML2 identity provider:

- [Spring Security SAML](https://docs.spring.io/spring-security/reference)
- [Pac4j](http://www.pac4j.org/docs/clients/saml.html)

## Troubleshooting

To enable additional logging, modify the logging configuration file to add the following:

```xml
<Logger name="org.opensaml" level="debug" additivity="false">
    <AppenderRef ref="casConsole"/>
    <AppenderRef ref="casFile"/>
</Logger>
<Logger name="PROTOCOL_MESSAGE" level="debug" additivity="false">
    <AppenderRef ref="casConsole"/>
    <AppenderRef ref="casFile"/>
</Logger>
```
