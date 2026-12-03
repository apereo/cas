---
layout: default
title: CAS - OpenID Connect Dynamic Registration
category: Protocols
---
{% include variables.html %}

# Dynamic Client Registration - OpenID Connect Authentication
       
Please study [the specification](https://openid.net/specs/openid-connect-registration-1_0.html) 
to learn more about dynamic client registration. Clients may also identify themselves with
[client ID metadata documents](OIDC-Authentication-Client-ID-Metadata-Documents.html), without registering first.

The registration endpoint accepts `POST` requests where the body of the request is to contain the
application registration record. By default, CAS operates in a `PROTECTED` mode where the registration 
endpoint requires user authentication.

{% include_cached casproperties.html properties="cas.authn.oidc.registration" %}
            
The registration endpoint's response on a successful operation will contain information about the registered entity
along with an access token found at `registration_access_token` which can be used to update or retrieve the registered
entity found at `registration_client_uri`.

A client secret is issued only to clients that authenticate with one: those that ask for `client_secret_basic`,
`client_secret_post` or `client_secret_jwt`, or name no authentication method. Public clients that register with `none`
receive no secret and exchange their authorization code with [PKCE](OAuth-ProtocolFlow-AuthorizationCode.html#proof-key-code-exchange-pkce) alone, and clients that
authenticate with keys or certificates (`private_key_jwt`, `tls_client_auth`) receive no secret either. A client that
changes its authentication method to one of these loses its secret, and a method that the discovery document does not
advertise is refused.

A client is given the scopes it asks for in its `scope` metadata that the discovery document advertises, or every
advertised scope when it asks for none; a request none of whose scopes can be granted is refused. The scopes that
register or configure clients, `client_registration_scope` and `client_configuration_scope`, are never given to a
registered client, not even one registered before this rule, so it cannot obtain a token that registers further clients. The registration response lists the
scopes, grant types and response types the client was given.

Refresh tokens are issued only to clients that register the `refresh_token` grant; the `offline_access` scope is
granted to those clients alone. A public client receives a new refresh token on every refresh, and the one it used
stops working, so a leaked refresh token cannot be replayed once the client has used it.

The redirect URIs of a registered client are matched exactly, case included: characters such as `.` and `?` stand for
themselves, and any number of redirect URIs can be registered. Clients registered with an earlier version keep the
pattern they were registered with until they update their registration.
     
## Protected Dynamic Client Registration

By default, CAS operates in a `PROTECTED` mode where the registration
endpoint requires user authentication via a specially-created *master* access token that contains
the necessary scopes that would allow the registration to proceed. Before you can register clients,
you will need to obtain this access token by sending a `GET` request to the `/oidc/initToken` endpoint.
This endpoint is protected with a Basic authentication scheme and will authenticate the request
using the credentials that are specified in CAS configuration for dynamic registration. The access token
that is received in the response should be passed as a `Bearer` authorization header to all dynamic registration requests.

The registration and client configuration endpoints answer as protected resources do, per
[RFC 6750](https://www.rfc-editor.org/rfc/rfc6750#section-3.1): a request without an access token receives a `401` with a
`WWW-Authenticate: Bearer` challenge, an unknown or expired token a `401` with `invalid_token`, and a token without the
required scope a `403` with `insufficient_scope`. A [DPoP-bound](OIDC-Authentication-DPoP.html) access token is accepted
only with the `DPoP` scheme and its proof, and a certificate-bound token only over a connection that presents its certificate.

## Client Configuration

Application definitions that are registered with CAS dynamically may be retrieved or updated using the `/oidc/clientConfig` endpoint.
This endpoint supports `GET` and `PATCH` requests for read and update operations. Each operation expects a `client_id` parameter
that allows CAS to locate the previously-registered entity for processing. Update requests using `PATCH` may also specify 
the updated registration requests in the request body. Update requests may also update the client's secrets and generate a new one
if the client secret is determined to be expired.
