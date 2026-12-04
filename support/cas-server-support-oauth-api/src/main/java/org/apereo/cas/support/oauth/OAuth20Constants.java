package org.apereo.cas.support.oauth;
import module java.base;

/**
 * This class has the main constants for the OAuth implementation.
 *
 * @author Jerome Leleu
 * @since 3.5.0
 */
public interface OAuth20Constants {

    /**
     * Internal attribute to indicate whether the incoming request is an access token request.
     */
    String REQUEST_ATTRIBUTE_ACCESS_TOKEN_REQUEST = "oauth.request.access-token";

    /**
     * Internal attribute to indicate that the incoming request authenticates its client, as requests to the token,
     * revocation, pushed authorization, backchannel authentication and verifiable credential endpoints do.
     */
    String REQUEST_ATTRIBUTE_CLIENT_AUTHENTICATION_REQUEST = "oauth.request.client-authentication";

    /**
     * Internal attribute to indicate that the callback of the login handshake validated a service ticket that comes from a
     * new login, in which the user presented credentials.
     */
    String REQUEST_ATTRIBUTE_NEW_LOGIN = "oauth.request.new-login";

    /**
     * Internal attribute that holds the profile that client authentication, an access token or the login handshake
     * established for the request.
     */
    String REQUEST_ATTRIBUTE_AUTHENTICATED_PROFILE = "oauth.request.authenticated-profile";

    /**
     * Profile attribute that records the client of the request that authenticated the profile.
     */
    String PROFILE_ATTRIBUTE_CLIENT_ID = "oauthClientId";

    /**
     * Session attribute that holds the profile of the user that the login handshake authenticated.
     */
    String SESSION_ATTRIBUTE_AUTHENTICATED_PROFILE = "oauthAuthenticatedProfile";

    /**
     * Session attribute that holds the URL of the request that the login handshake resumes after login.
     */
    String SESSION_ATTRIBUTE_REQUESTED_URL = "oauthRequestedUrl";

    /**
     * The prompt parameter.
     */
    String PROMPT = "prompt";

    /**
     * Device code flow verification uri.
     */
    String DEVICE_VERIFICATION_URI = "verification_uri";

    /**
     * Device code flow user code.
     */
    String DEVICE_USER_CODE = "user_code";

    /**
     * Device code flow device code.
     */
    String DEVICE_CODE = "device_code";

    /**
     * The device secret of native SSO (OpenID Connect Native SSO for Mobile Apps 1.0), which a client presents with
     * refresh token requests.
     */
    String DEVICE_SECRET = "device_secret";

    /**
     * Device code flow refresh interval.
     */
    String DEVICE_INTERVAL = "interval";

    /**
     * Authentication context reference values.
     */
    String ACR_VALUES = "acr_values";

    /**
     * Base OAuth 2.0 url.
     */
    String BASE_OAUTH20_URL = "/oauth2.0";

    /**
     * The redirect uri.
     */
    String REDIRECT_URI = "redirect_uri";

    /**
     * The Authorization Server is unable to meet the requirements of the Relying Party for the authentication of the End-User.
     */
    String UNMET_AUTHENTICATION_REQUIREMENTS = "unmet_authentication_requirements";

    /**
     * The response type.
     */
    String RESPONSE_TYPE = "response_type";

    /**
     * The response mode.
     */
    String RESPONSE_MODE = "response_mode";

    /**
     * The claims.
     */
    String CLAIMS = "claims";

    /**
     * {@code userinfo} claims found as claims request parameter.
     */
    String CLAIMS_USERINFO = "userinfo";

    /**
     * The request passed as a jwt.
     */
    String REQUEST = "request";

    /**
     * The grant type.
     */
    String GRANT_TYPE = "grant_type";
    /**
     * The assertion parameter.
     */
    String ASSERTION = "assertion";

    /**
     * The client id.
     */
    String CLIENT_ID = "client_id";

    /**
     * PKCE code challenge.
     */
    String CODE_CHALLENGE = "code_challenge";

    /**
     * PKCE code verifier.
     */
    String CODE_VERIFIER = "code_verifier";

    /**
     * PKCE code challenge method.
     */
    String CODE_CHALLENGE_METHOD = "code_challenge_method";

    /**
     * The client secret.
     */
    String CLIENT_SECRET = "client_secret";

    /**
     * The approval prompt.
     */
    String BYPASS_APPROVAL_PROMPT = "bypass_approval_prompt";

    /**
     * The authorization details parameter.
     */
    String AUTHORIZATION_DETAILS = "authorization_details";

    /**
     * The issuer_state is an opaque string value created by the Credential Issuer. It acts as a session identifier
     * to bind the incoming authorization request back to a specific backend context or user session established during an earlier step.
     */
    String ISSUER_STATE = "issuer_state";

    /**
     * Parameter to indicate the approval key
     * when checking for scope consent.
     */
    String SCOPES_APPROVAL_KEY = "approvalKey";

    /**
     * The scope request.
     */
    String SCOPE = "scope";

    /**
     * The scope of a token that registers clients, as the initial access token of OpenID Connect dynamic registration.
     */
    String CLIENT_REGISTRATION_SCOPE = "client_registration_scope";

    /**
     * The scope of a token that reads or changes the configuration of a client, as its registration access token.
     */
    String CLIENT_CONFIGURATION_SCOPE = "client_configuration_scope";

    /**
     * The code.
     */
    String CODE = "code";

    /**
     * The error.
     */
    String ERROR = "error";

    /**
     * The error description.
     */
    String ERROR_DESCRIPTION = "error_description";

    /**
     * The error with callback.
     */
    String ERROR_WITH_CALLBACK = "error_with_callback";

    /**
     * Unsupported response_type error.
     */
    String UNSUPPORTED_RESPONSE_TYPE = "unsupported_response_type";

    /**
     * The state.
     */
    String STATE = "state";

    /**
     * The access token.
     */
    String TOKEN = "token";

    /**
     * The access token.
     */
    String ACCESS_TOKEN = "access_token";

    /**
     * The refresh token.
     */
    String REFRESH_TOKEN = "refresh_token";

    /**
     * The client assertion type.
     */
    String CLIENT_ASSERTION_TYPE = "client_assertion_type";

    /**
     * The client assertion jwt.
     */
    String CLIENT_ASSERTION = "client_assertion";

    /**
     * The missing access token.
     */
    String MISSING_ACCESS_TOKEN = "missing_accessToken";

    /**
     * The expired access token.
     */
    String EXPIRED_ACCESS_TOKEN = "expired_accessToken";

    /**
     * The confirm view.
     */
    String CONFIRM_VIEW = "oauthConfirmView";

    /**
     * The oauthSessionStaleMismatchErrorView view.
     */
    String SESSION_STALE_MISMATCH = "oauthSessionStaleMismatchErrorView";

    /**
     * The device code approval view.
     */
    String DEVICE_CODE_APPROVAL_VIEW = "oauthDeviceCodeApprovalView";

    /**
     * The device code approved view.
     */
    String DEVICE_CODE_APPROVED_VIEW = "oauthDeviceCodeApprovedView";

    /**
     * The invalid client.
     */
    String INVALID_CLIENT = "invalid_client";

    /**
     * The invalid request.
     */
    String INVALID_REQUEST = "invalid_request";

    /**
     * The request object of the request cannot be decrypted or verified.
     */
    String INVALID_REQUEST_OBJECT = "invalid_request_object";

    /**
     * The invalid grant.
     */
    String INVALID_GRANT = "invalid_grant";

    /**
     * The invalid dpop.
     */
    String INVALID_DPOP_PROOF = "invalid_dpop_proof";

    /**
     * Error code that asks the client to retry with the server-provided nonce in its DPoP proof (RFC 9449, section 8).
     */
    String USE_DPOP_NONCE = "use_dpop_nonce";

    /**
     * The invalid token, per RFC 6750, section 3.1: the access token provided to a protected
     * resource is expired, revoked, malformed, or invalid for other reasons. Unlike the errors
     * above, which belong to the token endpoint, this one is answered with a 401 and a
     * {@code WWW-Authenticate} challenge.
     */
    String INVALID_TOKEN = "invalid_token";

    /**
     * The insufficient scope, per RFC 6750, section 3.1: the request requires higher privileges than the access token
     * provides. It is answered with a 403 and a {@code WWW-Authenticate} challenge that names the scope.
     */
    String INSUFFICIENT_SCOPE = "insufficient_scope";

    /**
     * The invalid scope.
     */
    String INVALID_SCOPE = "invalid_scope";

    /**
     * The invalid authorization details, per RFC 9396, section 5.
     */
    String INVALID_AUTHORIZATION_DETAILS = "invalid_authorization_details";

    /**
     * Access denied error.
     */
    String ACCESS_DENIED = "access_denied";

    /**
     * Authz pending error.
     */
    String AUTHORIZATION_PENDING = "authorization_pending";

    /**
     * Authz state.
     */
    String AUTHORIZATION_STATE = "authorization_state";

    /**
     * Authz state claims submitted.
     */
    String CLAIMS_SUBMITTED = "claims_submitted";

    /**
     * slow down error for when approval requests are too quick.
     */
    String SLOW_DOWN = "slow_down";

    /**
     * Expired device code or authentication request error.
     */
    String EXPIRED_TOKEN = "expired_token";

    /**
     * The authorize url.
     */
    String AUTHORIZE_URL = "authorize";

    /**
     * The introspection url.
     */
    String INTROSPECTION_URL = "introspect";

    /**
     * Header value to signal JWT responses for token introspection payloads.
     */
    String INTROSPECTION_JWT_HEADER_CONTENT_TYPE = "application/token-introspection+jwt";

    /**
     * The callback authorize url.
     */
    String CALLBACK_AUTHORIZE_URL = "callbackAuthorize";
    
    /**
     * The access token url.
     */
    String ACCESS_TOKEN_URL = "accessToken";

    /**
     * device authorization url.
     */
    String DEVICE_AUTHZ_URL = "device";

    /**
     * The token url.
     */
    String TOKEN_URL = "token";

    /**
     * The profile url.
     */
    String PROFILE_URL = "profile";

    /**
     * The revocation url.
     */
    String REVOCATION_URL = "revoke";

    /**
     * The remaining time in seconds before expiration.
     */
    String EXPIRES_IN = "expires_in";

    /**
     * The nonce parameter.
     */
    String NONCE = "nonce";

    /**
     * The token type parameter.
     */
    String TOKEN_TYPE = "token_type";

    /**
     * The bearer type.
     */
    String TOKEN_TYPE_BEARER = "Bearer";

    /**
     * The DPOP Token.
     */
    String TOKEN_TYPE_DPOP = "DPoP";

    /**
     * The token type of a token exchange that issues a token other than an access token (RFC 8693, section 2.2.1).
     */
    String TOKEN_TYPE_NOT_APPLICABLE = "N_A";

    /**
     * Client assertion type as jwt bearer.
     */
    String CLIENT_ASSERTION_TYPE_JWT_BEARER = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";

    /**
     * Registration endpoint URL.
     */
    String UMA_REGISTRATION_URL = "register";

    /**
     * resource set registration endpoint URL.
     */
    String UMA_RESOURCE_SET_REGISTRATION_URL = "resourceSet";

    /**
     * permission registration endpoint URL.
     */
    String UMA_PERMISSION_URL = "permission";

    /**
     * policy registration endpoint URL.
     */
    String UMA_POLICY_URL = "policy";

    /**
     * authorization registration endpoint URL.
     */
    String UMA_AUTHORIZATION_REQUEST_URL = "rptAuthzRequest";

    /**
     * claims collection endpoint URL.
     */
    String UMA_CLAIMS_COLLECTION_URL = "rqpClaims";

    /**
     * URL endpoint that exposes JWKS for token signing.
     */
    String UMA_JWKS_URL = "umaJwks";

    /**
     * UMA protection scope.
     */
    String UMA_PROTECTION_SCOPE = "uma_protection";

    /**
     * UMA authz scope.
     */
    String UMA_AUTHORIZATION_SCOPE = "uma_authorization";

    /**
     * requesting party claim.
     */
    String REQUESTING_PARTY_CLAIMS = "requesting_party_claims";

    /**
     * error details.
     */
    String ERROR_DETAILS = "error_details";

    /**
     * need information.
     */
    String NEED_INFO = "need_info";

    /**
     * The unauthorized client.
     */
    String UNAUTHORIZED_CLIENT = "unauthorized_client";

    /**
     * The requested resource is invalid, missing, unknown, or malformed.
     */
    String INVALID_TARGET = "invalid_target";

    /**
     * The request can only be granted after the end-user interacts with the authorization server.
     */
    String INTERACTION_REQUIRED = "interaction_required";

    /**
     * DPoP header.
     */
    String DPOP = "DPoP";

    /**
     * Header that carries a server-provided nonce for DPoP proofs (RFC 9449, section 8).
     */
    String DPOP_NONCE = "DPoP-Nonce";

    /**
     * Authorization request parameter that binds the authorization code to the SHA-256 JWK thumbprint of a DPoP key
     * (RFC 9449, section 10).
     */
    String DPOP_JKT = "dpop_jkt";

    /**
     * resource parameter.
     */
    String RESOURCE = "resource";

    /**
     * audience parameter.
     */
    String AUDIENCE = "audience";

    /**
     * requested_token_type parameter.
     */
    String REQUESTED_TOKEN_TYPE = "requested_token_type";

    /**
     * subject_token parameter.
     */
    String SUBJECT_TOKEN = "subject_token";

    /**
     * subject_token_type parameter.
     */
    String SUBJECT_TOKEN_TYPE = "subject_token_type";
    /**
     * issued_token_type parameter.
     */
    String ISSUED_TOKEN_TYPE = "issued_token_type";
    /**
     * actor_token parameter.
     */
    String ACTOR_TOKEN = "actor_token";
    /**
     * act claim.
     */
    String CLAIM_ACT = "act";

    /**
     * The sub claim.
     */
    String CLAIM_SUB = "sub";
    /**
     * The exp claim.
     */
    String CLAIM_EXP = "exp";

    /**
     * actor_token_type parameter.
     */
    String ACTOR_TOKEN_TYPE = "actor_token_type";

    /**
     * DPoP confirmation that is put inside access token as an attribute.
     */
    String DPOP_CONFIRMATION = "DPoPConfirmation";

    /**
     * X509 certificate hash used and collected during TLS authentication.
     */
    String X509_CERTIFICATE_DIGEST = "x509_digest";

    /**
     * Stateless property.
     */
    String CAS_OAUTH_STATELESS_PROPERTY = "org.apereo.cas.oauth.property.stateless";
}
