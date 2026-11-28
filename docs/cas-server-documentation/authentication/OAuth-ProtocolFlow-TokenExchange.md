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
  "@class" : "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId" : "^(https|imaps)://<redirect-uri>.*",
  "name" : "OAuthService",
  "id" : 100,
  "supportedGrantTypes": [ "java.util.HashSet", [ "urn:ietf:params:oauth:grant-type:token-exchange" ] ],
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "allowedResources": [ "java.util.HashSet", [ "..." ] ],
    "allowedAudience": [ "java.util.HashSet", [ "..." ] ],
    "allowedClientIds": [ "java.util.HashSet", [ "..." ] ],
    "allowedTokenTypes": [ "java.util.HashSet", [
      "urn:ietf:params:oauth:token-type:access_token",
      "urn:ietf:params:oauth:token-type:jwt"
    ] ]
  }
}
```

Furthermore, as it's shown the above example, one may define a dedicated token exchange policy that would control
the allowed resources, audience and token types for the token exchange operation. All fields defined for the
token exchange policy can accept regular expression patterns.

The `allowedResources` of the policy follow the same rule as the `allowedResources` of the
[service definition](OAuth-Authentication-Clients.html#resource-indicators): every requested `resource` must match one
of the patterns in full, case-sensitively, and a token exchange that names no `resource` is refused when the policy
defines any. When the service definition itself defines `allowedResources`, the requested resources must match those as
well, or the request is refused with `invalid_target`.

An application always exchanges the tokens issued to it. Tokens issued to other applications are exchanged only when
the `allowedClientIds` of its token exchange policy list the client ids of those applications, matched in full and
case-sensitively; otherwise the request is refused with `invalid_request`. Without such a list, a token issued to one
application can never be turned into a token of another.

When the token exchange policy defines no `allowedAudience`, a requested `audience` must be the client id of a
registered application; OpenID Connect also accepts its own issuer, as native SSO requests send it. Any other audience
is refused with `invalid_target`.

{% endtab %}

{% tab tokenexchangesvc Delegation %}

The following configuration is applicable to delegation token exchange flows where the client would provide
both a `subject_token` and an `actor_token`.

```json
{
  "@class" : "org.apereo.cas.support.oauth.services.OAuthRegisteredService",
  "clientId": "clientid",
  "clientSecret": "clientSecret",
  "serviceId" : "^(https|imaps)://<redirect-uri>.*",
  "name" : "OAuthService",
  "id" : 100,
  "supportedGrantTypes": [ "java.util.HashSet", [ "urn:ietf:params:oauth:grant-type:token-exchange" ] ],
  "tokenExchangePolicy": {
    "@class": "org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy",
    "allowedActorTokenTypes": [ "java.util.HashSet", [
      "urn:ietf:params:oauth:token-type:access_token",
      "urn:ietf:params:oauth:token-type:jwt"
    ]],
    "requiredActorTokenAttributes" : {
      "@class" : "java.util.HashMap",
      "memberOf" : [ "java.util.HashSet", [ ".*can-act-as.*" ] ]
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

```json
{
    "aud": "...",
    "iss":"...",
    "exp": 1234,
    "scope": "...",
    "sub": "user",
    "act": {
        "sub":"admin"
    }
}
```

When the subject token was itself issued for an actor, that actor is kept: exchanging the token without an `actor_token`
keeps its `act` claim, and a new actor becomes the current actor with the earlier one nested under it as the prior
actor, as RFC 8693 describes. A delegated token therefore never turns into a plain token for its subject.

```json
{
    "sub": "user",
    "act": {
        "sub": "admin",
        "act": {
            "sub": "service"
        }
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

| Subject Token Type                              | Issued Token Type                               | Description                                                                                            |
|-------------------------------------------------|-------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| `urn:ietf:params:oauth:token-type:access_token` | `urn:ietf:params:oauth:token-type:access_token` | Exchange an access token for another.                                                                  |
| `urn:ietf:params:oauth:token-type:access_token` | `urn:ietf:params:oauth:token-type:jwt`          | Exchange an access token for another as JWT.                                                           |
| `urn:ietf:params:oauth:token-type:access_token` | `urn:ietf:params:oauth:token-type:id_token`     | Exchange an access token for an [OpenID Connect ID token](../authentication/OIDC-Authentication.html). |
| `urn:ietf:params:oauth:token-type:jwt`          | `urn:ietf:params:oauth:token-type:access_token` | Exchange an access token issued as JWT for another.                                                    |
| `urn:ietf:params:oauth:token-type:jwt`          | `urn:ietf:params:oauth:token-type:jwt`          | Exchange an access token issued as JWT for another as JWT.                                             |

The following combinations of token types are supported for delegation operations:

| Subject Token Type                              | Issued Token Type                               | Description                                                |
|-------------------------------------------------|-------------------------------------------------|------------------------------------------------------------|
| `urn:ietf:params:oauth:token-type:access_token` | `urn:ietf:params:oauth:token-type:access_token` | Exchange an access token for another.                      |
| `urn:ietf:params:oauth:token-type:access_token` | `urn:ietf:params:oauth:token-type:jwt`          | Exchange an access token for another as JWT.               |
| `urn:ietf:params:oauth:token-type:jwt`          | `urn:ietf:params:oauth:token-type:access_token` | Exchange an access token issued as JWT for another.        |
| `urn:ietf:params:oauth:token-type:jwt`          | `urn:ietf:params:oauth:token-type:jwt`          | Exchange an access token issued as JWT for another as JWT. |

Subject and actor tokens of the `access_token` and `jwt` types are access tokens issued by CAS, presented as their
identifier or as the JWT CAS issued for them; such a JWT may be presented with either type. CAS verifies a JWT with the
signing and encryption keys of the application it was issued to, or with its default keys when the application defines
none, and takes everything else from the access token it keeps. A JWT that CAS cannot verify, or that does not stand for
such an access token, is refused.

The exchanged token never outlives the subject token: it expires no later than the subject token, and it belongs to the
single sign-on session of the subject token, as any token issued within that session does.

The exchanged token is bound to the [DPoP](OIDC-Authentication-DPoP.html) key or the client certificate the token
exchange request proves possession of, as tokens of other grants are. A subject token that is itself bound is only
exchanged by a request that proves it holds what the token is bound to: a DPoP proof made with the same key, or else
the request is refused with `invalid_dpop_proof`, or the same client certificate, or else the request is refused with
`invalid_request`.
   
## Delegation vs. Impersonation

When principal `A` impersonates principal `B`, `A` is given all the rights that `B` has within some defined rights context and 
is indistinguishable from `B` in that context. Thus, when principal `A` impersonates principal `B`, then insofar as any 
entity receiving such a token is concerned, they are actually dealing with `B`. It is true that some members of the 
identity system might have awareness that impersonation is going on, but it is not a requirement. For all intents 
and purposes, when `A` is impersonating B, `A` is `B` within the context of the rights authorized by the token. 

With delegation semantics, principal `A` still has its own identity separate from `B`, and it is explicitly understood that while `B` 
may have delegated some of its rights to `A`, any actions taken are being taken by `A` representing `B`. 
In a sense, `A` is an agent for `B`.
