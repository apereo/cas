---
name: cas-oauth-oidc
description: "Review and change CAS OAuth2/OIDC protocol behavior: token endpoint error mapping, RFC 8707 resource indicators, discovery metadata, DPoP (RFC 9449) and certificate-bound tokens (RFC 8705), client ID metadata documents, device user code approval, request objects and their keys, client registration, authorization response modes (fragment encoding), OIDC logout, token exchange (JWT subjects, native SSO). Use when touching support/cas-server-support-oauth* or support/cas-server-support-oidc* outside verifiable credentials and federation; for client authentication, access-token-protected endpoints, the authenticated profile and the login handshake, use cas-oauth-oidc-authentication; for OpenID Federation, cas-oidc-federation; for unsigned JWTs, cas-jwt."
---


# OAuth and OpenID Connect

## OAuth/OIDC token endpoint error mapping

- `OAuth20AccessTokenEndpointController` turns failures into OAuth errors in two places. A validator returning `false` is `invalid_grant`, but a validator that *throws* lands in the generic catch as `invalid_request`. So a validator must catch its own lookups: `TicketRegistry.getTicket(id, type)` throws `InvalidTicketException` for a missing ticket rather than returning `null`. Exceptions from extractors and generators go through `ACCESS_TOKEN_RESPONSE_EXCEPTIONS`, which is keyed by the exact class name (subclasses do not match) and defaults to `invalid_grant`.
- Grant-neutral exceptions in `org.apereo.cas.support.oauth.validator.token` map to the RFC 8628 / CIBA Core 1.0 polling errors: `OAuth20AuthorizationPendingException` → `authorization_pending`, `OAuth20ExpiredTokenException` → `expired_token`. Use these for any new polling grant rather than the device-code ones (`UnapprovedOAuth20DeviceUserCodeException`, `ThrottledOAuth20DeviceUserCodeApprovalException`, `InvalidOAuth20DeviceTokenException` → `invalid_grant`). The CIBA validator therefore lets expired and unapproved requests through; the extractor reports them.
- `TicketRegistry.getTicket(id)` and `getTicket(id, type)` delete an expired ticket and return nothing, so expired and unknown look the same. To report `expired_token`, look the ticket up with `getTicket(id, _ -> true)`, check `isExpired()`, and delete it yourself. That works only while the registry still holds the ticket: the registry cleaner, or a store with native TTL such as Redis, removes it, and from then on it is reported as unknown. Scenarios that assert `expired_token` set `cas.ticket.registry.cleaner.schedule.enabled=false`.
- `OidcConsentApprovalViewResolver` and `prompt=consent`: the consent view's Allow link is the original authorize URL plus `bypass_approval_prompt` and the approval key, so it still carries `prompt=consent`. Under that prompt, only `isConsentApprovalSubmitted` (a valid approval key) may let the request through; the service-level or global bypass may not. Returning a plain `false` there loops the consent screen forever.

## OAuth resource indicators (RFC 8707)

- Resource indicators live on the token (`OAuth20Token#getResources`/`setResources`; `BaseOAuth20Token`, the device code
  and the CIBA request keep them). The audience of a token has one rule, `OAuth20Utils.determineAudience`, used by the JWT
  access token and by introspection (whose generators receive the client's registered service): the token's fixed
  audience (`OAuth20Token#getAudience`, set by a token exchange to its audience or resource) or else the service
  `audience` (client id when undefined) plus the resources. The exchanged token never inherits the subject token's
  resources; `oidc-token-exchange` asserts this with a subject token issued for a resource.
- Both `allowedResources` (service and token exchange policy) are regular expressions matched by
  `RegisteredServiceOAuthResourceMatcher`: every requested resource must match one in full, case-sensitively. A token
  exchange checks the policy (which also requires a resource when it defines patterns) and, when defined, the service's
  own `allowedResources`. Rejected resources are logged at DEBUG only.
- `oauth2-login-devicecode` and `oidc-login-ciba` (poll) cover resources, `invalid_target` and the introspected audience
  for the device and CIBA flows.
- A rejected resource is `invalid_target` everywhere (RFC 8707): validators and extractors throw
  `OAuth20InvalidTargetException` (use `OAuth20Utils.verifyRequestedResources`), which the token endpoint maps in both its
  validation and extraction phases; the authorization endpoint and CIBA write the error themselves.
- Resources are given to the code, access token, refresh token and device code factories when the ticket is created
  (the `create` overloads that take `resources`; the older signatures delegate with none). Do not set them afterwards.
- Consent: the approval key covers the requested resources (appended only when there are some, so earlier remembered
  decisions stay valid), and the OAuth and OIDC consent views list them (`screen.oauth.confirm.resources*`, every bundle).
  `oauth2-login-authzcode` covers consent, token endpoint narrowing, refresh and `invalid_target` end to end.
- At the token endpoint, a code or refresh token grant may narrow the access token to some of its resources
  (`OAuth20Utils.narrowRequestedResources`; the service's `allowedResources` when the grant carries none); the refresh
  token keeps all the resources of its grant (`determineRefreshTokenResources`).
- Every compactor of an OAuth ticket that carries resources (code, access token, refresh token, device code, pushed
  authorization request) must write and restore them, and the access token compactor its fixed audience; a new token field is a compact layout change (see the stateless registry section).
- Request objects may carry list-valued claims such as `resource` as a single string; the parameter resolver reads
  `String[]` and collection claims through `getJwtRequestClaimValues`, so do not call `getStringArrayClaim` directly.
- The login round-trip does not lose request parameters: after `callbackAuthorize`, the callback restores the saved original
  `/authorize` URL with every value; the callback URL's own parameters only feed the login flow.

## Token exchange (RFC 8693)

- Subject and actor tokens of the `access_token` and `jwt` types go through `OAuth20Utils.resolveAccessToken`: an opaque id
  or a CAS JWT, verified by `OAuth20JwtAccessTokenDecodableCipher` with the keys of the service its header names
  (`RegisteredServiceCipherExecutor.CUSTOM_HEADER_REGISTERED_SERVICE_ID`, OIDC signs JWT access tokens that way), then
  its `jti` loaded from the registry. The registry token is the subject (principal, scopes, client, TGT); never read
  `sub`/`iss` claims or call `unpack(Optional.empty(), ...)` for tokens CAS issued, which only tries the default keys.
  Service JWT keys may be symmetric secrets the client holds, so claims verified with them prove nothing.
- An ID token is a subject only for native SSO and only with the device-secret actor
  (`OidcTokenExchangeGrantTypeTokenRequestValidator.ensureDeviceSecretActorToken`, called by the validator and the OIDC
  extractor; `invalid_request`). `BaseTokenSigningAndEncryptionService.decode` checks no `exp` or `aud`. The OIDC
  extractor builds the ID token's user with `buildIdTokenUserProfile`: the subject and the claims other than protocol ones
  (`aud`, `exp`, `sid`, `sid_ref`, `ds_hash`...), never the client profile of the request.
- The exchanged token carries the subject's ticket-granting ticket (`TokenExchangeRequest.ticketGrantingTicket`; native
  SSO: the session of `sid_ref`) and `OAuth20DefaultTokenGenerator.limitExpirationToSubjectToken` caps its lifetime at
  the subject's; keep both when changing the exchange path.
- Who may exchange whose tokens is the requester's policy: a client always exchanges its own tokens, others' only when
  `allowedSubjectClientIds` lists their client ids (full, case-sensitive match; `verifySubjectClient`, `invalid_request`).
  Actors follow the same rule with `allowedActorClientIds`: the validator resolves the actor (`extractActorClientId`;
  OIDC: an ID token verified with its client's keys; the native SSO device secret names no client) and refuses another
  client's actor in `verifyActorClient`. Keep the two lists named alike.
  Without `allowedAudience`, an `audience` must be a registered client id (`isRegisteredAudience`; OIDC adds its issuer,
  which native SSO sends), else `invalid_target`. Native SSO is cross-client, so the second app's policy lists the first.
  Both policy fields are also Palantir wizard fields (`palantir-services-wizard-oauth.js`, suggestions, and the
  `palantir-services-editor` round trip).
- A refused actor refuses the exchange (never issue without it), and `OAuth20DefaultTokenGenerator.determineActor` keeps
  the subject token's `act`, nesting it under a new actor (RFC 8693 section 4.1). `act` holds `sub` and `client_id`: the
  base extractor stamps the actor token's client id on the actor authentication (`client_id` attribute; ID-token actors
  get it from the authentication builder), and `determineActor` reads it from there. `iss` waits for E1 (external
  actors). Per-user actor authorization is the policy's `allowedActorsAttribute` (in `canSubjectTokenActAs`): the
  subject token's principal attribute of that name must list the actor's `sub`, exactly (never authentication
  attributes: the OIDC `claims` request parameter lands there, so a client could name its own actors); `may_act` is
  not issued or read yet.
- The exchanged token goes through `bindProofOfPossession` like other grants, and the validator's `verifyTokenBinding`
  makes a DPoP-bound subject or actor token need a proof with its key (`invalid_dpop_proof`) and a certificate-bound one
  the client's certificate digest on the profile (`invalid_request`).
- Native SSO (Native SSO for Mobile Apps draft 07, section 4): the OIDC extractor's `extractRequest` drops an
  `audience` that is the issuer and asks for a refresh token when the application generates them (the generator issues
  it with the exchanged scopes, in the subject's session); the response adds `id_token` with `openid`
  (`OAuth20AccessTokenResponseResult.subjectTokenType`). The device secret is a proof, not an actor:
  `verifyDeviceSecret` checks `isActorTokenTypeAllowed`, the `ds_hash` (`MessageDigest.isEqual`) and the session, and
  the exchange has no `act`. The OIDC validator's `ensureConsentIsNotRequired` answers `interaction_required`
  (`OAuth20InteractionRequiredException`, mapped by the token endpoint) unless the approval prompt is bypassed.
- Native SSO device secrets (draft 07, sections 3.2 and 3.4.3): `OidcIdTokenGeneratorService.determineDeviceSecret`
  issues them for the code and refresh grants with `device_sso`. A refresh request's `device_secret` (read by
  `AccessTokenRefreshTokenGrantRequestExtractor`, carried by `AccessTokenRequestContext`, the response result and
  `IdTokenGenerationContext`) is kept when valid: the refreshed ID token gets its `ds_hash` and `sid_ref` and the
  response no `device_secret`. A missing or invalid one gets a new secret with an ID token bound to it; never rotate a
  valid one. Validity is a `TransientSessionTicket` record keyed by a digest of the secret itself (never by `ds_hash`,
  which ID tokens disclose) and naming the TGT, expiring with the TGT; stateless TGTs get no record, so each refresh
  there issues a new secret.
- Token exchange resolves each token, application, ID token and native SSO session once per request through
  `OAuth20TokenExchangeResolution` (oauth-core-api): the validator `begin`s it, the extractor reads through it and `end`s
  it in a `finally`, keyed by what the request presented (`accessToken`, `registeredService`, `resolve(kind, key, ...)`;
  OIDC: `OidcTokenExchangeGrantTypeTokenRequestValidator.verifyIdToken`, `locateTicketGrantingTicket(request, claims)`).
  New lookups on the exchange path go through it, not straight to the registry or the services manager.
- A token exchanged by another client than the subject's is issued for the requester's service
  (`AuthenticationBuilder.buildService`), as other grants do; only a same-client exchange keeps the subject's service.
- An exchanged access token is built by `OAuth20DefaultTokenGenerator.exchangeTokenForAccessToken`, not
  `createAccessToken`: it records `TOKEN_EXCHANGE` and response type `NONE`, keeps only how the user signed in
  (`keepUserAuthentication`: date, `authenticationMethod`, handlers, `credentialType`, the MFA context attributes; from
  the session, else the subject token) and runs the customizers through `customizeAccessToken`. Never copy the subject's
  authentication attributes wholesale: scope, DPoP/`cnf`, `act` and claims belong to the subject's request.
- An access token created for response type `id_token` (implicit `id_token`, the ID-token token exchange) only carries
  what the ID token is built from: the generator never stores it (`isAccessTokenStored`), and
  `OAuth20DefaultAccessTokenFactory` neither tracks it under the session nor applies `maxActiveTokens` to it. It keeps
  its session reference: the ID token's `jti`, `sid` and `auth_time` come from the session.
- Revoke OAuth tokens with `OAuth20Utils.revokeToken(registry, id)`, never a bare `deleteTicket`: it takes a refresh
  token's access tokens and, recursively, the tokens exchanged from a token, which the generator records under the
  subject (`getExchangedTokensTicketId`, `EXCHANGED_TOKENS`, a transient ticket expiring with the latest recorded token).
  The revocation endpoint, code replay and the token management endpoint use it. Such index records are created
  without a service: a transient ticket is a `ServiceAwareTicket`, and `ticketRegistry.countTicketsFor(service)` (the
  `maxActiveTokens` check) would count one that names the application.
- Token exchange policy `requireActorToken` (interface `requiresActorToken()`, deliberately not a bean getter so Jackson
  adds no property) is checked in the validator; the native SSO device secret does not satisfy it. `maxTimeToLive` is
  applied by the generator's `limitExpirationToTokenExchangePolicy` to exchanged access tokens and, in
  `generateRefreshToken` for the token exchange grant, to the native SSO refresh token, through the same
  `limitExpiration` as the subject cap; exchanged ID tokens follow the access token.
- Refresh tokens in token exchange (RFC 8693 section 3). As subject: only the client's own, only with the requester's
  `allowRefreshTokenSubject` (`allowsRefreshTokenSubject()`, not a bean getter; `verifyRefreshTokenSubject` runs before
  `verifySubjectClient`, so `allowedSubjectClientIds` never extends to them); resolved by
  `OAuth20Utils.resolveRefreshToken` (JWT decoded as the refresh grant does) through `OAuth20TokenExchangeResolution`.
  The exchange path takes the subject as `OAuth20Token` (`determineActor`, `keepUserAuthentication`, the scope filter's
  five-argument `filter`). The access token factory copies `authorization_details` from the token it is given
  (`OAuth20Utils.getAuthorizationDetails`: codes and refresh tokens), so `exchangeTokenForAccessToken` clears them on
  the exchanged token: exchanged tokens carry none. As issued token: `isIssuableTokenType` needs `generateRefreshToken` and the refresh grant;
  `exchangeTokenForRefreshToken` builds it like an exchanged access token (`buildExchangedAuthentication`), with the
  targets as audience and both caps, refuses a stateless registry (compact tickets drop `act`), and the response is the
  RFC shape (`buildRefreshTokenResponseModelForTokenExchange`: `access_token`, `N_A`, no `refresh_token` member). Such a
  refresh token is recognized by its authentication's `grant_type` (token exchange), which rotation hands on
  (`isExchangedRefreshToken`); it carries the exchange's requested resources (the extractor sets the context's
  `resources`), so the refresh grant's `narrowRequestedResources` holds requests to them. The refresh grant keeps its
  audience and expiry on refreshed and replacement tokens (`keepExchangedRefreshTokenLimits`; a request naming other
  resources narrows the access token's audience to them only when they are among the targets, checked by
  `verifyExchangedRefreshTokenTargets` before the refresh token is consumed, else `invalid_target`) and records them under it (`recordTokensRefreshedFromExchange`, which also links a
  renewed refresh token's record both ways), so revoking the subject still reaches them.
- Token exchange policy patterns match the whole value: resources and client-id lists case-sensitively
  (`RegisteredServiceOAuthResourceMatcher`), `allowedAudience`, the token-type lists and `requiredActorTokenAttributes`
  ignoring case (the policy's `matches`); never `RegexUtils.find`. Every requested audience must match.
- Targets (RFC 8693 section 2.1): read every repeated `resource` and `audience` with `resolveRequestedResources` and
  `resolveRequestedAudience`; `resolveRequestParameters` reads only the first value of a parameter (split on spaces).
  The extractor puts audiences then resources in `AccessTokenRequestContext.tokenExchangeTargets` (the first resource
  stays the token's service), and the generator makes them the exchanged token's audience, which the JWT and
  introspection take through `OAuth20Utils.determineAudience`.
- A requested ID token is the issued token (RFC 8693 section 2.2.1): the OIDC response generator's
  `buildIdTokenResponseModelForTokenExchange` puts it in `access_token` with `TOKEN_TYPE_NOT_APPLICABLE` (`N_A`) and its
  own `expires_in`, no `id_token` member, and generates it with response type `id_token`, so it has no `at_hash` over
  the transient access token, which is never stored. The validator's `isIssuableTokenType` admits access tokens and
  JWTs, and OIDC adds ID tokens for OIDC applications; `OidcIdTokenGeneratorService.limitExpirationToAccessToken` caps
  an exchanged ID token at the exchanged (so the subject) token's expiry.
- Token exchange errors follow RFC 8693 section 2.2.2: the validator throws (generic catch, `invalid_request`) for an
  invalid request or subject token and `OAuth20InvalidTargetException` when the policy's `isTargetAllowed` refuses;
  extraction-phase refusals of the actor throw `OAuth20InvalidRequestException` (mapped to `invalid_request` by
  `ACCESS_TOKEN_RESPONSE_EXCEPTIONS`; a plain `IllegalArgumentException` there is `invalid_grant`). The native SSO
  device-secret path keeps `invalid_grant` for an ended session, as the draft asks. A disallowed grant type is still
  `invalid_grant`, as for every grant.
- An access token issued with a DPoP proof is always returned as a JWT (the encodable cipher's
  `shouldEncodeAsJwt`), whatever the service says; tests read an access token from a response with
  `OAuth20Utils.resolveAccessToken(ticketRegistry, accessTokenJwtBuilder, value)`, never `ticketRegistry.getTicket(value)`.
- Tests encode a mock access token as a JWT with `OAuth20JwtAccessTokenEncoder.toEncodableCipher(context, service, token,
  token.getService(), true)` after `servicesManager.save(service)`, which assigns the id the JWT header names. Scenarios:
  `oauth2-token-exchange`, `oidc-token-exchange` (JWT subjects, another client, native SSO refusals).

## OpenID Connect discovery metadata

- Discovery metadata is a contract, not a description: RFC 8414 makes some entries mandatory *because* of what others advertise. `token_endpoint_auth_signing_alg_values_supported` MUST be present when `private_key_jwt` or `client_secret_jwt` is in `token_endpoint_auth_methods_supported` (and MUST NOT contain `none`). When adding an entry to one list, check whether the specification makes a second entry mandatory as a result.
- Nothing in CAS's own test suite reads this metadata as a client would, so missing entries stay invisible until a real relying party parses it. Treat a third-party client's complaint about metadata as a CAS defect until the specification says otherwise.
- Do not assert that encoding a JWT twice gives the same string. The OIDC test `keystore.jwks` holds an RSA key marked
  `"use": "enc"` and an EC key; only the EC key signs, and ECDSA (like RSA-PSS and any JWE) is randomized. Compare decoded
  values or headers, and hash the token actually issued (`IdTokenGenerationContext.encodedAccessToken`) when checking
  `at_hash`.

## Sender-constrained tokens (DPoP)

- CAS mints DPoP-bound tokens but the protected-resource half of RFC 9449 is thin. `BaseOAuth20Controller.getAccessTokenFromRequest` is the single place every protected resource resolves a token from, and it parses the authorization scheme by name; a token type CAS is willing to issue has to be listed there or the token is silently unusable, reported as `[access_token]: [null]` and then `INVALID_TICKET`.
- The two Nimbus verifiers are not interchangeable. `DPoPTokenRequestVerifier` belongs to the token endpoint and checks `htm`, `htu` and `jti`; `DPoPProtectedResourceRequestVerifier` belongs to every other endpoint and additionally binds the proof to the token through `ath` and to the confirmation recorded at issuance. `OAuth20ProofOfPossessionValidator` now has one method for each: `validate` and `validateProtectedResourceRequest`. A resource endpoint that calls the wrong one appears to work, because `htu` still matches, while checking nothing that matters.
- `ath` hashes the access token *as the client presented it*, not its decoded identifier. Pass `getAccessTokenFromRequest(...).getKey()`, never `getValue()`.
- Before reporting a gap here, read the endpoint. The userinfo endpoint was already doing the resource verification correctly in an overridden `validateAccessToken`, and the defect worth reporting was the redundant second call beside it -- the opposite shape from the one first assumed. Grepping for the validator bean found the wrong call and missed the right one.
- Identifiers that arrive on an unauthenticated request parameter are not identities. Under grants that carry their own proof of authorization -- the OpenID4VCI pre-authorized code above all -- `client_id` is whatever the wallet felt like sending. Resolve from the authenticated profile, then the token, then the parameter.
- DPoP nonces (RFC 9449 sections 8 and 9) are transient session tickets, like attestation challenges, through `BaseTransientSessionNonceService` (one marker property per kind, so a challenge is never accepted as a nonce). Nimbus treats an empty set of accepted nonces as "a `nonce` claim is prohibited", so a verifier must be handed the proof's own nonce (`OAuth20DPoPNonceService.getAcceptedNonces`) and CAS checks it afterwards (`isAccepted`); the protected resource verifier's single-`Nonce` overload with `null` prohibits the claim too. On failure the fresh nonce goes on the servlet response before `InvalidDPoPNonceException` is thrown, and each endpoint maps it: `400 use_dpop_nonce` at the token endpoint and in combined mode, `OAuth20Utils.useDPoPNonceResponse(algs)` (`401` + `WWW-Authenticate: DPoP error="use_dpop_nonce"`) at resources and Heimdall. The validator runs before the authorization code is consumed, so the client retries with the same code.
- `dpop_jkt` (RFC 9449 section 10) is an authentication attribute of the authorization request, like `state` and `nonce`: `OAuth20AuthorizeEndpointController.bindProofOfPossessionKey` adds it, the pushed authorization request keeps all authentication attributes and merges them into the authorization at `/authorize`, and the stateless code compactor retains it explicitly. A `DPoP` header at PAR goes through `OAuth20ProofOfPossessionValidator.validateKeyBinding`, which verifies without touching the profile (`validate` records the proof and its thumbprint on it), and its thumbprint is passed on as a request attribute. The token endpoint compares the code's `dpop_jkt` with the `DPoPConfirmation` the validator put on the profile.
- `dpop_bound_access_tokens` (RFC 9449 section 5.2) is `dpopBoundAccessTokens` on the service. With no `DPoP` header, `validate` resolves the client as it would for a proof (profile, then token, then `client_id`) and throws `InvalidDPoPProofException`, which the token endpoint answers with `400 invalid_dpop_proof` before any grant is redeemed. Grants with no authenticated client profile (device code polling, JWT bearer) call `validateTokenRequest(request, response, service)` instead, which hands the proof and its thumbprint to the extractor as request attributes; `BaseAccessTokenGrantRequestExtractor` lets them win over the profile's, which may be a stale one kept in the session. `DPoPTokenRequestVerifier` requires `htm` to be `POST`, so a device poll by `GET` cannot be bound. The device token generator rebuilds its request context, so a new context field must be copied there too. Do not wrap a call that throws `InvalidDPoP*Exception` in jOOλ `Unchecked`: it comes out as `UncheckedException`, the endpoint's catch misses it, and the client gets `invalid_request`.
- Client secrets: request parameters are already decoded by the container, so `resolveRequestParameter` (which URL-decodes
  again) must never be used for `client_secret`; `resolveClientIdAndClientSecret` reads it with `getParameter`. Basic credentials
  are form-url-decoded (RFC 6749 2.3.1) by `OAuth20Utils.readClientBasicAuthorization`, falling back to the raw value when it is
  not valid form-encoding; every secret check goes through `OAuth20Utils.isValidClientSecret`, which also accepts the secret as
  sent in the Basic header, because MCP SDK clients (`btoa(id:secret)`) skip the encoding.
- `OidcJwtAuthenticator` verifies a `client_secret_jwt` assertion with the application's unexpired client secrets (SpEL, then
  `oauthRegisteredServiceCipherExecutor`, UTF-8 bytes as the HMAC key per OIDC Core 10.1) when `tokenEndpointAuthenticationMethod`
  is `client_secret_jwt` or blank, and still adds the `jwks` keys (a raw secret there is the deprecated fallback). An HMAC key shorter
  than the algorithm's hash output is skipped in `isVerificationKeyUsable` with a warning naming the application; jose4j would reject it
  anyway, only with a generic warning. Puppeteer: `oidc-login-jwt-hmac-metadata-cors` covers `clientSecret` with `client_secret_jwt`,
  `oidc-login-jwt-rsa` covers `private_key_jwt`; keep each service's method matching how its script signs.
- A DPoP-bound access token is accepted at a protected resource only as `Authorization: DPoP <token>` (RFC 9449 section 7.2). `validateProtectedResourceRequest` checks the scheme itself, before the proof, and throws `DPoPBoundAccessTokenDowngradeException`; the profile and VC endpoints answer `401 invalid_token` through `BaseOAuth20Controller.unauthorized`, whose challenge uses the scheme the client sent. `getAccessTokenFromRequest` prefers the `access_token`/`token` parameters over the header, so the check compares the presented token with the header's. Tests and puppeteer scenarios that present a bound token at a resource must send it in that header.
- Protected resources outside the OAuth controllers (the access token interceptor, Heimdall, the MCP endpoint filter) call `OAuth20Utils.verifyProofOfPossession(request, response, presented, token, validator)`, which covers the DPoP scheme for unbound tokens, the certificate thumbprint, the proof and the nonce, and returns the `401` with its challenge; never re-implement those checks or refuse sender-constrained tokens outright.
- A DPoP proof is signed with a key the client picks, so it proves possession of that key and nothing about the client.
  `DefaultOAuth20ProofOfPossessionValidator.adjustUserProfile` records only `DPoP` and `DPoPConfirmation` on the
  authenticated profile, never the proof's claims: grant validators trust the profile's `client_id`, and a proof
  claiming another client's id let one client redeem another's codes. On 8.0.x and 7.3.x the pac4j
  `OidcDPoPAuthenticator` authenticates public clients only (no secret, method unset or `none`); it used to
  authenticate any client named by `client_id`, with no secret.
- Refresh tokens of public clients (`OAuth20Utils.isPublicClient`: no secret, auth method unset or `none`) carry `DPoPConfirmation` in their authentication (`OAuth20DefaultTokenGenerator.bindRefreshTokenToProofOfPossessionKey`). The refresh grant's authentication is the refresh token's, so its access tokens inherit the confirmation; `BaseOAuth20TokenRequestValidator.verifyBoundProofOfPossessionKey(token, attribute, manager)` makes the proof match first, for codes (`dpop_jkt`) and refresh tokens alike. A refresh token built from a ticket-granting ticket alone has no authentication, so read it null-safely. A public client redeems a code only with PKCE.
- Stateless compactors keep only the authentication attributes they are told to retain. `DPoPConfirmation` is retained for access and refresh tokens (`dpop_jkt` for codes); without it a DPoP-bound token expands as a plain bearer token. A new binding attribute must be added there too.
- Certificate-bound tokens (RFC 8705): `OAuth20X509Authenticator` leaves the certificate thumbprint (`x509_digest`) on the client's profile; the extractor copies it to `AccessTokenRequestContext.x509CertificateDigest` and the token generator puts it on the access token's authentication, so every grant is bound, not only `client_credentials` (whose principal is the client profile). `OAuth20Utils.getBoundCertificateThumbprint` and `isBoundCertificatePresented` (the `jakarta.servlet.request.X509Certificate` request attribute, as pac4j uses at the token endpoint) are shared by `OAuth20Utils.verifyProofOfPossession` and Heimdall. A test or puppeteer call that presents a certificate-bound token at a resource must also present the client certificate (`requestAttr` in MockMvc, the `httpsAgent` argument of `cas.doPost`).
- `tls_client_certificate_bound_access_tokens` (RFC 8705 section 3.4) is `tlsClientCertificateBoundAccessTokens` on the service, enforced next to `dpopBoundAccessTokens` in `DefaultOAuth20ProofOfPossessionValidator` (`validate` for profile-authenticated grants, `validateTokenRequest` for device code polling and the JWT bearer grant): the request's authenticated profile must be this client's and carry `x509_digest`, or `CertificateBoundAccessTokenRequiredException` becomes `400 invalid_request` before any grant is redeemed. A new service flag also belongs in dynamic registration (request, translator, response utils), the Palantir switch list in `servicestab.html` and the MCP `CasOidcTools.OidcClient` summary.
- PAR runs the authorization request validators in `OidcHandlerInterceptorAdapter.preHandle`, before client
  authentication. Failures are answered `400` JSON (RFC 9126 section 2.3) by `writePushedAuthorizationRequestError`
  with the error the validator recorded through `setErrorDetails`; never redirect from PAR. Refusals that only the
  response builder can make go through `OAuth20AuthorizationResponseBuilder.verifyPushedAuthorizationRequest`.
- The validator owns the header checks of RFC 9449 section 4.3. `getProofOfPossessionHeader` refuses a second `DPoP` header (`HttpServletRequest.getHeader`, like pac4j's `getRequestHeader` before it, silently returns the first), and `getSignedProofOfPosessionJwt` turns a parse failure into `InvalidDPoPProofException`, so a value that is not a JWS is `invalid_dpop_proof` rather than `invalid_request`. Read the header through the former, never with `getHeader(DPOP)`; PAR has no check of its own any more.
- Protected resources map proof failures in one place, `OAuth20Utils.verifyProofOfPossession` (called by `BaseOAuth20Controller.verifyProofOfPossession` for profile/userinfo and VC, and by `OAuth20AccessTokenAuthenticationInterceptor`): `use_dpop_nonce`, `invalid_token` for a downgrade, `invalid_dpop_proof` for anything else, each a `401` with a challenge. A `DPoP` challenge carries `algs` (RFC 9449 section 7.1) from `OAuth20ProofOfPossessionValidator.getAcceptedSigningAlgorithms()`, which is the discovery `dpop_signing_alg_values_supported` in order: `unauthorized` adds it whenever the scheme is `DPoP`, and `useDPoPNonceResponse` and Heimdall's `unauthenticated` take it as an argument.

## Client ID metadata documents

- `OidcClientIdMetadataDocumentResolver` (`DefaultOidcClientIdMetadataDocumentResolver`) runs at the top of
  `OidcHandlerInterceptorAdapter.preHandle` for every OIDC endpoint with a `client_id` parameter: an `https://` client id is
  fetched, checked and saved as an `OidcRegisteredService` (property `oidcClientIdMetadataDocument`, refresh instant in
  `oidcClientIdMetadataDocumentRefresh`, expiration = last fetch + retention with delete-when-expired, evaluation order
  `Integer.MAX_VALUE`) so every other client lookup works unchanged. Off by default
  (`cas.authn.oidc.registration.client-id-metadata-document.enabled`).
- It reuses the DCR translator and then undoes what does not fit: no client secret, exact `\Q...\E` redirect URIs instead
  of the translator's `|`-joined regex, empty post-logout URIs (the translator maps them to `logoutUrl`, which CAS calls
  for back-channel logout). Metadata CAS would fetch server-side (`jwks_uri`, `sector_identifier_uri`, back-channel
  endpoints) is refused, because only the document fetch is SSRF-checked.
- `DefaultOidcClientIdMetadataDocumentFetcher` resolves the host, requires every address to be public
  (`isPublicAddress`) and pins them with `HttpExecutionRequest.resolvedAddresses`, with redirects off, one attempt,
  `maximumResponseSize` 5 KB and the CAS `httpClient` for TLS. Tests inject a permissive address policy and host resolver
  and serve the document over plain HTTP from `MockWebServer(false, ...)`: with pinned addresses the request gets a
  dedicated client, and the self-signed `MockWebServer(true, ...)` certificate fails the handshake there. Never add a
  setting that relaxes the address check. Expiration dates on services are written as a `ZonedDateTime` truncated to
  seconds; a `LocalDateTime` with fractions makes `DateTimeUtils.zonedDateTimeOf` warn on every expiration check.
- Consent for these clients is never bypassed (`OidcConsentApprovalViewResolver`); `confirm.html` shows `clientIdHost`,
  `redirectHost` and a loopback warning (`screen.oidc.confirm.cimd.*`, every bundle).

## Device user code approval

- The approval form at `/oauth2.0/device` carries `approvaltoken`, an HMAC of the ticket-granting ticket id keyed by the
  TGC signing and encryption keys (the TGT id itself when they are blank, so it holds on every node), and
  `OAuth20DeviceUserCodeApprovalEndpointController` checks it before it looks the user code up. Spring Security CSRF covers
  only the endpoints that configurers declare, and the authorization endpoint sets no CSRF cookie, so nothing else protects
  that POST: keep the check, and keep the hidden input in `deviceCodeApproval.html`. Error keys live under
  `cas.oauth.device.error.*`.
- CSRF protection for `CasWebSecurityConfigurer`s (how to declare protected paths): see the `cas-web-security` skill.

## Request objects and keys

- Encrypted request objects (OIDC Core 6.3.1): `OidcRequestObjectDecrypter` (oidc-core-api, bean `oidcRequestObjectDecrypter`)
  decrypts with every encryption key of the OIDC keystore with a private key, any rotation state (read through
  `OidcJsonWebKeystoreGeneratorService`, like the JWKS endpoint; the keystore cache holds only current keys, but clients
  encrypt to whatever the JWKS lists; the decrypter takes it as a `Supplier` because it is an `@EventListener` for
  keystore events that the generator publishes while it is created, so a direct dependency is a circular reference
  whenever the keystore is generated at startup), by `kid` or each key in turn; algorithms limited to the discovery lists, `zip`
  refused; an encrypted unsigned payload becomes a `PlainJWT`. It runs through the
  `DefaultOAuth20RequestParameterResolver.decryptRequestObject` hook (OIDC resolver overrides it) before
  `JwtBuilder.unpack`, which verifies with the client's keys; never let `unpack` see a JWE: its service cipher decrypts
  with the private keys of the client's own JWKS. The federation interceptor decrypts through an `ObjectProvider` (no OIDC
  bean on TA/intermediate instances) and keeps replay digests on the encrypted object. Discovery defaults advertise only
  `RSA-OAEP`, `RSA-OAEP-256`, `ECDH-ES*` (no `RSA1_5`, no symmetric key wrap).
- Request objects that cannot be decrypted or verified: `OAuth20RequestParameterResolver.isRequestObjectVerified`, checked
  in `BaseOAuth20AuthorizationRequestValidator.preValidate` after the redirect URI, refuses with `invalid_request_object`
  (callback). The resolver itself still answers such a request from the query parameters (the claims are dropped), so
  anything reading parameters before the validators must not trust them; tests that pass a `request` must sign it with
  a key the client's JWKS publishes for signing.
- Request objects: `DefaultOAuth20RequestParameterResolver.unpackRequestObject` is the verification hook; the unpacked
  request object is cached as a request attribute, so tests need a fresh request for each verification they assert;
  `OidcRequestParameterResolver` verifies `HS*` with the client's secrets that `OAuth20ClientSecretValidator` (expiry,
  cipher executor) keeps, decoded (min length per alg via
  `MACSigner.getMinRequiredSecretLength`), the rest through `JwtBuilder.unpack` with the client's keys. Clients without
  keys otherwise fall back to CAS's own token keys, which never verify a client's object.
- `OidcRequestObjectDecrypter.getDecryptionKeys()` is the cached (JWKS cache period) source of CAS encryption keys in
  any rotation state; the OID4VP verifier decrypts `direct_post.jwt` with it after its current keys. `RSA1_5` is filtered
  from the permit list and from discovery. `oidcDefaultJsonWebKeystoreCache` holds CURRENT keys only.
- OIDC keystore key algorithms: `OidcJsonWebKeyStoreUtils.getSigningAlgorithm(JsonWebKey)` is the one curve-to-`alg`
  map (P-256/384/521, secp256k1, RSA → `RS256`, else null); reuse it (OID4VC issuer and verifier do) instead of writing
  another. Generated EC signing keys carry it, EC encryption keys carry no `alg` (like RSA ones). Key size 384 → P-384,
  512 or 521 → P-521, anything else → P-256.
  `OidcJsonWebKeystoreGeneratorService.toJsonWebKeyStore` corrects stored EC keys whose `ES*` `alg` does not match
  the curve (and drops it from `enc` keys), so every reader of the keystore (cache, JWKS endpoint, rotation, decrypter)
  sees fixed keys; rotation persists them. `isSigningAlgorithmCompatible` checks the curve for EC keys. jose4j refuses
  to sign with an `ES*` algorithm of another curve ("expects a key using P-521 but was P-256").
- Use `OidcIssuerService.determineIssuer(Optional.empty())` (strips the trailing slash) for identifiers others compare
  to the entity id (OID4VP `openid_federation:` client id); the raw `cas.authn.oidc.core.issuer` may end with `/`.

## Client registration

- Redirect URIs to service ids: always `OidcClientRegistrationUtils.toServiceId` (delegates to
  `OidcRedirectUriUtils` in oidc-services: `(?-i)^(Pattern.quote|...)$`, full-regex match; `(?-i)` because
  `RegexUtils.createPattern` is case-insensitive by default) and back with `toRedirectUris` for registration responses
  (older `^(\Q..\E)$` ids still parse); never join raw URIs (`.` matched look-alike hosts, `?` broke URIs with a query,
  `,` never matched). Used by dynamic registration, client ID metadata documents, federation. Anything that reads a
  host from a service id must go through `toRedirectUris` (`UriComponentsBuilder` finds no host after `(?-i)`); the
  pairwise sector identifier does: first redirect URI host, else the client id for built ids, else null.
- Pairwise subjects for clients CAS registers: `cas.authn.oidc.core.pairwise-subject-salt`, read at generation time from
  the `Environment` by `PairwiseOidcRegisteredServiceUsernameAttributeProvider` for generators without a salt (never
  stored in service definitions). Federation refuses an RP that asks for `pairwise` without it; dynamic registration
  registers a salt-less provider when it has none, else `withSalt(random)`; an update keeps the provider and its
  generator (`assignSaltIfMissing` only salts a salt-less Shibboleth generator when CAS has no salt); read the salt with
  `getPairwiseSubjectSalt(Environment)` (federation too, through a `Supplier`); a salt-less generator is cloned
  (`SerializationUtils.clone`, keeps subclasses; falls back to a default generator with the same attribute when it
  cannot be serialized) and salted at runtime. Sectors must be verified: for CAS-built service ids only
  `OidcRedirectUriUtils.toSectorHost` (web URIs, `http(s)://` with a readable non-loopback host, Spring
  `UriComponentsBuilder`) and `toSectors` (that host, or "" for the client's own sector for any other or loopback URI;
  `https:/x` or hostless web URIs refused); never `new URI(uri).getHost()` (drops IDN/underscore hosts, throws on `{`)
  nor hosts of private-use schemes. Hand-defined service ids (`toRedirectUris(id) == [id]`) keep the lenient
  `UriComponentsBuilder.fromUriString(serviceId).getHost()` (`^https://host/...` gives `host`, `^https?://host/...` none,
  `^https://.*` gives `.*`); no host at all gives the client id as sector, never null. Legacy dynamic ids (`a|b` joined
  before 8.1) are hand-defined for this rule until a client configuration PATCH rebuilds them with `toServiceId`, which
  changes their sector and `sub`; hand-written `^(\Q…\E)$` ids count as CAS-built. The generator copy WARNs once per
  generator class. Sector URIs need a non-blank host equal to `toHost`. DCR fetches `sector_identifier_uri` with a `DefaultOidcClientIdMetadataDocumentFetcher` (public
  addresses, no redirects, one attempt, 64 KB, any content type, strict JSON); federation fetches it through the federation client inside the
  resolution (counted in the budget), refuses http/refused targets/4xx/bad lists, and throws
  `OidcFederationResolutionUnavailableException` for IO/5xx/budget so the RP is not negative-cached.
- The DCR translator validates the request before touching the given service, and the client configuration endpoint
  translates a `SerializationUtils.clone` of the registered service (the services manager hands out its cached
  instance); any clone or translation failure is `400 invalid_client_metadata`. GET renews an expired secret on a clone
  too, falling back to the cached instance only when it cannot be cloned.
- Scopes of clients CAS registers (DCR and client ID metadata documents, both through the translator): the requested
  `scope` within `discovery.scopes`, all of them when none is asked, never `client_registration_scope` or
  `client_configuration_scope` (the protected registration endpoint takes any token with the registration scope, so a
  registered client holding it could mint registration tokens through a login), `offline_access` only with the
  `refresh_token` grant (`OidcServiceRegistryListener` turns `generateRefreshToken` on for `offline_access` at every
  load, so the two must agree). The listener also strips the registration scopes from such clients registered earlier.
  The registration access token is built directly by the factory and needs no service scope.
- Secrets of clients CAS registers: `OidcClientRegistrationUtils.usesClientSecret` (blank method or `client_secret_*`);
  `none`, key and certificate methods get none and lose an existing one on update, and the response then has neither
  `client_secret` nor `client_secret_expires_at` (`0` for a secret without expiry, RFC 7591 3.2.1). The method must be
  in the effective discovery settings (`OidcConfigurationContext.getDiscoverySettings()`, which adds the attestation
  methods), not the raw properties. Public clients with refresh tokens rotate them (`renewRefreshToken`, RFC 9700).
- Address policy shared by core and federation: `DefaultOidcClientIdMetadataDocumentFetcher.isPublicAddress` (client
  documents) and `isAllowedWithPrivateNetworks(InetAddress|URL)` (federation, client `jwks` URLs: only
  link-local/any-local/multicast refused; IP literals always checked, host names skipped through a JVM proxy). IPv4-mapped
  `::ffff:0:0/96` is a 16-byte `AddressBlock` built from bytes: `InetAddress.getByName("::ffff:…")` returns an
  `Inet4Address`, so tests of mapped DNS answers need `Inet6Address.getByAddress(null, bytes, null)`. Client keys at an http(s) `jwks` URL are read through a `UrlResource` without
  redirects (5 s timeouts), checked before any request.

## Authorization response modes

- `OAuth20ResponseModeFragmentBuilder` percent-encodes every parameter name and value (`UriUtils.encode`, so a space is
  `%20`) and keeps the redirect URI's query as it was encoded. Spring's `RedirectView` expands `{...}` as URI template
  variables by default: a decoded `state` carrying JSON (1Password's "Unlock with SSO") failed the redirect with
  `Model has no value for key`, and `&`, `=`, `#` or spaces broke the fragment. A builder that assembles the whole URL
  itself encodes the values and calls `setExpandUriTemplateVariables(false)`; the query mode leaves its parameters in the
  model, which `RedirectView` encodes when it appends them.
- Tests that read only `RedirectView.getUrl()` never reach template expansion: render the view with
  `MockHttpServletRequest`/`MockHttpServletResponse` and decode the `Location` fragment (`DefaultOAuth20AuthorizationModelAndViewBuilderTests`).
  `oidc-debugger-code-login-fragment` sends a JSON `state` end to end.

## Replay records, expressions, service lookups and logout

- Replay records in the ticket registry must outlive acceptance: set `ExpirationPolicy.class.getName()` to a
  `HardTimeoutExpirationPolicy` of `max(transient lifetime, until no longer acceptable)` (transient lifetime from
  `factory.getExpirationPolicyBuilder().buildTicketExpirationPolicy()`). Federation request objects: at most 10 minutes
  (`exp - now`, `exp - iat`); DPoP: `2 x skew` (nimbus accepts `iat` within ±skew). Never rely on the default TST lifetime.
- Never run client-supplied values through `SpringExpressionLanguageValueResolver`: its context exposes `#env`,
  `#environmentVars` and `#systemProperties` as maps, and map indexing needs no method or property access, so the
  allow-listed context still reads them. Service `jwks` goes through `OidcJsonWebKeyStoreUtils.resolveJsonWebKeySet`
  (expressions for locations only, inline JSON literal); federation and dynamic registration store inline JSON, and the
  `kid` of a client's keys is echoed in JWE headers. Dynamic registration also rejects expressions at intake
  (`OidcJsonWebKeyStoreJacksonDeserializer`), federation metadata does not pass through it.
- `WebApplicationServiceFactory.createService(url)` copies the current request's parameters into the service attributes,
  and the OAuth/OIDC service locator finds a service by its `client_id` attribute alone. Looking up a URL taken from the
  request (a redirect or logout URI) that way finds the requesting client whatever the URL is. Remove `client_id` from
  the service first, or check that the located service matches the URL (`OidcLogoutEndpointController`).
- Endpoint detection from requests: `OidcRequestSupport.isRequestForEndpoint` (decoded path within the application, no
  path parameters or trailing slash, as handler mappings match); never `getRequestURI()`/`getRequestURL().endsWith`,
  which `/oidc/oidcAuthoriz%65` or `;x=y` bypasses. `OAuth20HandlerInterceptorAdapter.doesUriMatchPattern` strips
  `;params` before decoding, so the OAuth/OIDC interceptors see `/oidc/oidcPushAuthorize;x=y` as PAR. MockMvc tests of encoded paths need `get(URI.create(...))`
  (the String template re-encodes `%`).
- CIBA signed authentication requests (`OidcCibaController.validateRequestObject`): asymmetric only, `iss` = client,
  `aud` contains the issuer, `exp`/`iat`/`nbf`/`jti` required, within the OIDC core skew, `iat` not in the future,
  exp − iat and exp − nbf at most 60 minutes (FAPI CIBA), `jti` kept as a transient session ticket until exp + skew;
  refused with `invalid_request`. The controller wraps a request without `client_id` with the authenticated client id
  (`withAuthenticatedClientId`), since the request parameter resolver verifies request objects with the client of the
  `client_id` parameter.
- OIDC logout follows a `post_logout_redirect_uri` that matches any registered CAS service, not only the client's own
  URIs. That is intended: deployments are expected to tighten the service registry and remove the catch-all
  `^(https|imaps)://.*` service, so do not report it as an open redirect
  (`OidcLogoutEndpointControllerTests.verifyPostLogoutRedirectToAnotherRegisteredApplication`).
- OpenID Federation: see the `cas-oidc-federation` skill. Unsigned JWTs and token signing rules shared with other modules: see the `cas-jwt` skill.
