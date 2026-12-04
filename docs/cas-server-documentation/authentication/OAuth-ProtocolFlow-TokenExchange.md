---
layout: default
title: CAS - OAuth Protocol Flow - Token Exchange
category: Authentication
---

{% include variables.html %}

# OAuth Protocol Flow - Token Exchange

The token exchange protocol is an extension to OAuth 2.0 that allows one OAuth 2.0 token to be
exchanged for another type of token. This exchange typically occurs between different entities in a
system, such as a client exchanging an access token for another access token with different scopes, etc.

| Endpoint                | Parameters                                                                                              | Response                          |
|-------------------------|---------------------------------------------------------------------------------------------------------|-----------------------------------|
| `/oauth2.0/accessToken` | `grant_type=...&resource=https://...&subject_token=...&subject_token_type=...&requested_token_type=...` | New exchanged token and its type. |

## Application Configuration

The requested grant type must be `urn:ietf:params:oauth:grant-type:token-exchange`. This grant type must also be
specified for
the relevant registered service definition.

{% tabs tokenexchangesvc %}

{% tab tokenexchangesvc <i class="fa fa-masks-theater px-1"></i> Impersonation %}

```json
{
  "@class": "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId": "^(https|imaps)://<redirect-uri>.*",
  "name": "OAuthService",
  "id": 100,
  "supportedGrantTypes": [
    "java.util.HashSet",
    [
      "urn:ietf:params:oauth:grant-type:token-exchange"
    ]
  ],
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "allowedResources": [
      "java.util.HashSet",
      [
        "..."
      ]
    ],
    "allowedAudience": [
      "java.util.HashSet",
      [
        "..."
      ]
    ],
    "allowedSubjectClientIds": [
      "java.util.HashSet",
      [
        "..."
      ]
    ],
    "allowedActorClientIds": [
      "java.util.HashSet",
      [
        "..."
      ]
    ],
    "maxTimeToLive": "PT5M",
    "allowedTokenTypes": [
      "java.util.HashSet",
      [
        "urn:ietf:params:oauth:token-type:access_token",
        "urn:ietf:params:oauth:token-type:jwt"
      ]
    ]
  }
}
```

Furthermore, as it's shown the above example, one may define a dedicated token exchange policy that would control
the allowed resources, audience and token types for the token exchange operation. All fields defined for the
token exchange policy can accept regular expression patterns, which must match the whole value: the allowed audience,
token types and actor token types, and the values of the required actor token attributes, ignoring case; the resources
and
client ids, case-sensitively. Every requested audience must match one of the allowed audiences.

The `allowedResources` of the policy follow the same rule as the `allowedResources` of the
[service definition](OAuth-Authentication-Clients.html#resource-indicators): every requested `resource` must match one
of the patterns in full, case-sensitively, and a token exchange that names no `resource` is refused when the policy
defines any. When the service definition itself defines `allowedResources`, the requested resources must match those as
well, or the request is refused with `invalid_target`.

An application always exchanges the tokens issued to it. Tokens issued to other applications are exchanged only when
the `allowedSubjectClientIds` of its token exchange policy list the client ids of those applications, matched in full
and case-sensitively; otherwise the request is refused with `invalid_request`. Without such a list, a token issued to
one application can never be turned into a token of another. The exchanged token belongs to the requesting application,
as tokens of other grants do, and not to the application the subject token was issued to.

The same holds for the actor token: an application always acts with the tokens issued to it, and presents an actor
token issued to another application only when the `allowedActorClientIds` of its token exchange policy list that
application; otherwise the request is refused with `invalid_request`. The actor token is validated as the subject token
is, and an actor token that is bound to a DPoP key or a client certificate needs the same proof.

When the token exchange policy defines no `allowedAudience`, a requested `audience` must be the client id of a
registered application; OpenID Connect also accepts its own issuer, as native SSO requests send it. Any other audience
is refused with `invalid_target`.

A request may name several target services with repeated `resource` and `audience` parameters, as
[RFC 8693](https://www.rfc-editor.org/rfc/rfc8693#section-2.1) allows. Each of them is checked as described above, a
`resource` must be an absolute URI without a fragment, and the exchanged token is issued for all of them: its audience
lists every requested audience and resource.

{% endtab %}

{% tab tokenexchangesvc Delegation %}

The following configuration is applicable to delegation token exchange flows where the client would provide
both a `subject_token` and an `actor_token`.

```json
{
  "@class": "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId": "^(https|imaps)://<redirect-uri>.*",
  "name": "OAuthService",
  "id": 100,
  "supportedGrantTypes": [
    "java.util.HashSet",
    [
      "urn:ietf:params:oauth:grant-type:token-exchange"
    ]
  ],
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "requireActorToken": true,
    "allowedActorTokenTypes": [
      "java.util.HashSet",
      [
        "urn:ietf:params:oauth:token-type:access_token",
        "urn:ietf:params:oauth:token-type:jwt"
      ]
    ],
    "requiredActorTokenAttributes": {
      "@class": "java.util.HashMap",
      "memberOf": [
        "java.util.HashSet",
        [
          ".*can-act-as.*"
        ]
      ]
    }
  }
}
```

The subject (`sub` claim) of the subject_token is used to make the request. The actor (`act` claim) of the produced
token in the end
is the same as the subject of the `actor_token` used to make the request. This for example indicates delegation and
identifies an `admin`
as the current actor to whom authority has been delegated to act on behalf of a `user`. An actor that the token exchange
policy does not accept refuses the request; the token is never issued without it.

An application whose token exchanges must always be delegation sets `requireActorToken` in its token exchange policy: a
request without an `actor_token` would impersonate the subject, and is refused with `invalid_request`. The device secret
of [native SSO](OIDC-Authentication-NativeSSO-MobileApps.html) proves the subject token rather than naming an actor, so
it does not satisfy this; applications that use native SSO leave `requireActorToken` off.

```json
{
  "aud": "...",
  "iss": "...",
  "exp": 1234,
  "scope": "...",
  "sub": "user",
  "act": {
    "sub": "admin",
    "client_id": "admin-console"
  }
}
```

The `act` claim names the actor by the subject of the actor token and by `client_id`, the client the actor token was
issued to, which tells apart actors that act through different applications.

When the subject token was itself issued for an actor, that actor is kept: exchanging the token without an `actor_token`
keeps its `act` claim, and a new actor becomes the current actor with the earlier one nested under it as the prior
actor, as RFC 8693 describes. A delegated token therefore never turns into a plain token for its subject.

```json
{
  "sub": "user",
  "act": {
    "sub": "admin",
    "client_id": "admin-console",
    "act": {
      "sub": "service",
      "client_id": "backend"
    }
  }
}
```

By default, an actor that the token exchange policy accepts may act for any user whose tokens the application exchanges.
To decide per user, the token exchange policy names an attribute of the user in `allowedActorsAttribute`: the values of
that attribute list who may act for that user, and an actor token is accepted only when its subject equals one of them,
in full and case-sensitively. The subject is the one the actor token carries, the `sub` of the issued `act` claim: for an
ID token issued to an application that uses pairwise subject identifiers, that is the pairwise value. A user without the attribute has no one acting for them, and the request is refused with
`invalid_request`. The attribute is a principal attribute of the user, read from the subject token as it was issued;
authentication attributes are not consulted, since some of them come from the request.

```json
{
  "@class": "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId": "^(https|imaps)://<redirect-uri>.*",
  "name": "OAuthService",
  "id": 100,
  "supportedGrantTypes": [ "java.util.HashSet", [ "urn:ietf:params:oauth:grant-type:token-exchange" ] ],
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "allowedActorsAttribute": "delegates"
  }
}
```

Delegation semantics are typically expressed in a token by including information about both the primary subject of
the token as well as the actor to whom that subject has delegated some of its rights. Typically, in the request,
the `subject_token` represents the identity of the party on behalf of whom the token is being requested while the
`actor_token` represents the identity of the party to whom the access rights of the issued token are being delegated.

{% endtab %}

{% endtabs %}

## Supported Exchanges

The following combinations of token types are supported for impersonation operations:

| Subject Token Type                               | Issued Token Type                                | Description                                                                                            |
|--------------------------------------------------|--------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:access_token`  | Exchange an access token for another.                                                                  |
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:jwt`           | Exchange an access token for another as JWT.                                                           |
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:id_token`      | Exchange an access token for an [OpenID Connect ID token](../authentication/OIDC-Authentication.html). |
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:refresh_token` | Exchange an access token for a refresh token.                                                          |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:access_token`  | Exchange an access token issued as JWT for another.                                                    |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:jwt`           | Exchange an access token issued as JWT for another as JWT.                                             |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:refresh_token` | Exchange an access token issued as JWT for a refresh token.                                            |
| `urn:ietf:params:oauth:token-type:refresh_token` | `urn:ietf:params:oauth:token-type:access_token`  | Exchange a refresh token of the application for an access token.                                       |
| `urn:ietf:params:oauth:token-type:refresh_token` | `urn:ietf:params:oauth:token-type:jwt`           | Exchange a refresh token of the application for an access token as JWT.                                |

An ID token is issued only to OpenID Connect applications, with the `openid` scope, and is the issued token itself, as
[RFC 8693](https://www.rfc-editor.org/rfc/rfc8693#section-2.2.1) describes: the response carries it in `access_token`,
with the token type `N_A`, since it is not an access token, and its own lifetime in `expires_in`. No access token is
issued along with it. Like any exchanged token, the ID token expires no later than the subject token.

A refresh token is issued when the request asks for `urn:ietf:params:oauth:token-type:refresh_token`, and only to
applications that are given refresh tokens and may use the `refresh_token` grant; others are refused with
`invalid_request`. As [RFC 8693](https://www.rfc-editor.org/rfc/rfc8693#section-2.2.1) notes, a token exchange typically
issues no refresh token, so applications ask for one only when they need to keep acting on the subject's behalf without
asking again. The refresh token is the issued token itself: the response carries it in `access_token`, with the token
type `N_A` and its own lifetime in `expires_in`, and no access token is issued along with it; the application obtains
access tokens from it with the refresh token grant. It is built as an exchanged access token is, with the same subject,
actor, scopes and record of how the user signed in, and it keeps the requested audience and resources. It expires no
later than the subject token, and within the `maxTimeToLive` of the token exchange policy. The refresh token grant keeps
those limits: the access tokens refreshed from it, and the refresh token that replaces it when refresh tokens are
renewed, keep its audience and actor and expire no later than it does. A refresh request may name `resource` values only
among the targets of the exchange, which narrows the audience of that access token to them; any other is refused with
`invalid_target`, and the refresh token stays valid. A stateless ticket registry cannot keep what such a refresh token
carries, so a token exchange there does not issue refresh tokens.

An application may also exchange its own refresh tokens, when its token exchange policy sets
`allowRefreshTokenSubject`. A refresh token is presented to CAS only, by the application it was issued to, so refresh
tokens of other applications are refused with `invalid_request` even when the policy lists those applications among its
`allowedSubjectClientIds`. Exchanging a refresh token does not renew it, so a stolen refresh token exchanged this way
escapes the detection of reused refresh tokens that renewing them provides; leave this off unless the application needs
it, and prefer exchanging the access token it refreshes instead.

```json
{
  "@class": "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId": "^(https|imaps)://<redirect-uri>.*",
  "name": "OAuthService",
  "id": 100,
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "allowRefreshTokenSubject": true
  }
}
```

The following combinations of token types are supported for delegation operations:

| Subject Token Type                               | Issued Token Type                                | Description                                                             |
|--------------------------------------------------|--------------------------------------------------|-------------------------------------------------------------------------|
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:access_token`  | Exchange an access token for another.                                   |
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:jwt`           | Exchange an access token for another as JWT.                            |
| `urn:ietf:params:oauth:token-type:access_token`  | `urn:ietf:params:oauth:token-type:refresh_token` | Exchange an access token for a refresh token.                           |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:access_token`  | Exchange an access token issued as JWT for another.                     |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:jwt`           | Exchange an access token issued as JWT for another as JWT.              |
| `urn:ietf:params:oauth:token-type:jwt`           | `urn:ietf:params:oauth:token-type:refresh_token` | Exchange an access token issued as JWT for a refresh token.             |
| `urn:ietf:params:oauth:token-type:refresh_token` | `urn:ietf:params:oauth:token-type:access_token`  | Exchange a refresh token of the application for an access token.        |
| `urn:ietf:params:oauth:token-type:refresh_token` | `urn:ietf:params:oauth:token-type:jwt`           | Exchange a refresh token of the application for an access token as JWT. |

Subject and actor tokens of the `access_token` and `jwt` types are access tokens issued by CAS, presented as their
identifier or as the JWT CAS issued for them; such a JWT may be presented with either type. CAS verifies a JWT with the
signing and encryption keys of the application it was issued to, or with its default keys when the application defines
none, and takes everything else from the access token it keeps. A JWT that CAS cannot verify, or that does not stand for
such an access token, is refused.

The exchanged token never outlives the subject token: it expires no later than the subject token, and it belongs to the
single sign-on session of the subject token, as any token issued within that session does. The `maxTimeToLive` of the
token exchange policy, an ISO-8601 duration such as `PT5M` or a number of seconds, shortens that further: exchanged
access, ID and refresh tokens, and the refresh token of native SSO, live no longer than that, whatever the expiration
policies of the application allow. Revoking the subject token revokes the tokens exchanged from it as well, and the
tokens exchanged from those in turn, whether it is revoked at the [revocation endpoint](OAuth-Authentication.html),
along
with the refresh token it was issued with, or removed from the registry by the token management endpoint. An exchanged
refresh token takes the access tokens refreshed from it, and the refresh token that replaced it, along. When a refresh
token that tokens were exchanged from is renewed, revoking the refresh token that replaced it revokes them as well.

With a [stateless ticket registry](../ticketing/Stateless-Ticket-Registry.html), exchanged access tokens carry their
actor
in the token itself, so delegation works as described here; the limits of that registry apply, such as tokens that
cannot be revoked, and a token exchange there issues no refresh tokens.

The exchanged token records the token exchange grant type, which is what token introspection and access tokens issued as
JWTs report as its `grant_type`. It keeps how the user signed in: the time of the authentication, its authentication
methods and its multifactor authentication context, from which `auth_time`, `amr` and `acr` are built. These are taken
from the single sign-on session of the subject token, or from the subject token when it has no session. Its scopes are
the requested scopes that both the subject token and the application were granted, and it keeps the claims the subject
token was requested with. The proof of possession of the subject token is not carried over, and neither are
authorization details ([RFC 9396](https://www.rfc-editor.org/rfc/rfc9396)): an exchanged token carries none. Access
token customizations that apply to tokens issued by CAS apply to exchanged tokens as well.

The exchanged token is bound to the [DPoP](OIDC-Authentication-DPoP.html) key or the client certificate the token
exchange request proves possession of, as tokens of other grants are. A subject token that is itself bound is only
exchanged by a request that proves it holds what the token is bound to: a DPoP proof made with the same key, or else
the request is refused with `invalid_dpop_proof`, or the same client certificate, or else the request is refused with
`invalid_request`.

## Errors

Refused token exchange requests receive the following errors,
as [RFC 8693](https://www.rfc-editor.org/rfc/rfc8693#section-2.2.2)
describes them:

| Error                  | Reason                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
|------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `invalid_request`      | The request is invalid: a subject or actor token that is missing, unknown, expired or cannot be verified, tokens of an application the policy does not list, an actor or a requested token type the policy does not allow, an actor the attribute of the user named by the policy does not list, a requested token type CAS cannot issue to the application, an ID token requested without the `openid` scope, a refresh token as subject token that the policy does not allow or that was issued to another application, no actor token when the token exchange policy requires one, or a certificate-bound subject or actor token without its client certificate. |
| `invalid_target`       | A requested `resource` or `audience` that the application or its token exchange policy does not allow, a `resource` that is not an absolute URI without a fragment, or, when refreshing a refresh token issued by a token exchange, a `resource` outside the targets of the exchange.                                                                                                                                                                                                                                                                                                                                                                               |
| `invalid_dpop_proof`   | A DPoP-bound subject or actor token without a DPoP proof made with its key.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| `invalid_scope`        | Requested scopes that the subject token was not granted.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| `interaction_required` | For native SSO, an application that asks the end-user for consent, as it does when it does not bypass the approval prompt.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
| `invalid_grant`        | A client not allowed to use the token exchange grant, or, for native SSO, a device secret that does not match the ID token or a single sign-on session that has ended.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |

## Delegation vs. Impersonation

When principal `A` impersonates principal `B`, `A` is given all the rights that `B` has within some defined rights
context and
is indistinguishable from `B` in that context. Thus, when principal `A` impersonates principal `B`, then insofar as any
entity receiving such a token is concerned, they are actually dealing with `B`. It is true that some members of the
identity system might have awareness that impersonation is going on, but it is not a requirement. For all intents
and purposes, when `A` is impersonating B, `A` is `B` within the context of the rights authorized by the token.

With delegation semantics, principal `A` still has its own identity separate from `B`, and it is explicitly understood
that while `B`
may have delegated some of its rights to `A`, any actions taken are being taken by `A` representing `B`.
In a sense, `A` is an agent for `B`.
