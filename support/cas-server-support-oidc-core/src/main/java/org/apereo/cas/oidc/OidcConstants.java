package org.apereo.cas.oidc;

import module java.base;
import org.apereo.cas.support.oauth.OAuth20Constants;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.apache.commons.text.WordUtils;
import org.springframework.http.MediaType;

/**
 * This is {@link OidcConstants}.
 *
 * @author Misagh Moayyed
 * @since 5.0.0
 */
public interface OidcConstants {

    /**
     * User code parameter in CIBA requests.
     */
    String USER_CODE = "user_code";
    /**
     * Binding message specified in CIBA requests.
     */
    String BINDING_MESSAGE = "binding_message";
    /**
     * Client notification token specified in CIBA requests.
     */
    String CLIENT_NOTIFICATION_TOKEN = "client_notification_token";
    /**
     * Id token hint specified in authn requests.
     */
    String ID_TOKEN_HINT = "id_token_hint";
    /**
     * Login hint specified in CIBA requests.
     */
    String LOGIN_HINT = "login_hint";
    /**
     * Login hint token specified in CIBA requests.
     */
    String LOGIN_HINT_TOKEN = "login_hint_token";
    /**
     * Requested expiry specified in CIBA requests.
     */
    String REQUESTED_EXPIRY = "requested_expiry";
    /**
     * ACR passed in the ID token.
     */
    String ACR = "acr";
    /**
     * Authentication method reference passed in the ID token.
     */
    String AMR = "amr";

    /**
     * JTI claim.
     */
    String JTI = "jti";
    /**
     * Issued at claim.
     */
    String IAT = "iat";
    /**
     * Not before claim.
     */
    String NBF = "nbf";
    /**
     * Audience claim.
     */
    String AUD = "aud";
    /**
     * JWKS claim.
     */
    String JWKS = "jwks";
    /**
     * Keys claim.
     */
    String KEYS = "keys";
    /**
     * VC pre authorized code parameter.
     */
    String PRE_AUTHORIZED_CODE = "pre-authorized_code";
    /**
     * VC tx code parameter.
     */
    String TX_CODE = "tx_code";
    /**
     * The Authorization Server MUST NOT display any authentication or consent user interface pages.
     */
    String PROMPT_NONE = "none";
    /**
     * The Authorization Server SHOULD prompt the End-User for re-authentication.
     */
    String PROMPT_LOGIN = "login";
    /**
     * The Authorization Server SHOULD prompt the End-User consent.
     */
    String PROMPT_CONSENT = "consent";
    /**
     * Request URI parameter used in PAR requests.
     */
    String REQUEST_URI = "request_uri";
    /**
     * The preferred username claim.
     */
    String CLAIM_PREFERRED_USERNAME = "preferred_username";
    /**
     * The authentication time claim.
     */
    String CLAIM_AUTH_TIME = "auth_time";
    /**
     * The access token hash.
     */
    String CLAIM_AT_HASH = "at_hash";
    /**
     * The refresh token hash.
     */
    String CLAIM_RT_HASH = "urn:openid:params:jwt:claim:rt_hash";
    /**
     * The authentication request id hash for CIBA.
     */
    String CLAIM_AUTH_REQ_ID = "urn:openid:params:jwt:claim:auth_req_id";
    /**
     * The session identifier claim.
     */
    String CLAIM_SESSION_ID = "sid";
    /**
     * The session identifier that may be reversed back to the registry.
     */
    String CLAIM_SESSION_REF = "sid_ref";
    /**
     * The ID token.
     */
    String ID_TOKEN = "id_token";
    /**
     * For native SSO, the device secret contains relevant data to the device
     * and the current users authenticated with the device.
     */
    String DEVICE_SECRET = "device_secret";
    /**
     * The issuer parameter.
     */
    String ISS = "iss";
    /**
     * The txn claim.
     * The txn Claim is used to build audit trails across the
     * parties involved in an OpenID Connect transaction.
     */
    String TXN = "txn";
    /**
     * The ds_hash value provides a binding between the
     * id_token and the issued device_secret.
     */
    String DS_HASH = "ds_hash";
    /**
     * The max age.
     */
    String MAX_AGE = "max_age";
    /**
     * The authentication request id in CIBA.
     */
    String AUTH_REQ_ID = "auth_req_id";
    /**
     * The {@code ui_locales} parameter.
     * End-User's preferred languages and scripts for the user interface, represented
     * as a space-separated list of language tag values, ordered by preference.
     */
    String UI_LOCALES = "ui_locales";
    /**
     * Base OIDC URL.
     */
    String BASE_OIDC_URL = "oidc";
    /**
     * Logout url.
     */
    String LOGOUT_URL = "oidcLogout";
    /**
     * Oidc authorize url path segment url.
     */
    String AUTHORIZE_URL = "oidcAuthorize";
    /**
     * CIBA backchannel authn endpoint.
     */
    String CIBA_URL = "oidcCiba";
    /**
     * Oidc access token url path segment url.
     */
    String ACCESS_TOKEN_URL = "oidcAccessToken";
    /**
     * Oidc token url path segment url.
     */
    String TOKEN_URL = "oidcToken";
    /**
     * Oidc profile url path segment url.
     */
    String PROFILE_URL = "oidcProfile";
    /**
     * Oidc VC credential url path segment.
     */
    String VC_CREDENTIAL_URL = "oidcVcCredential";
    /**
     * OIDC VC presentation request path segment.
     */
    String VC_PRESENTATION_REQUEST_URL = "oidcVcPresentationRequest";
    /**
     * OIDC VC presentation response path segment.
     */
    String VC_PRESENTATION_RESPONSE_URL = "oidcVcPresentationResponse";
    /**
     * OIDC VC presentation result path segment, polled by the relying party that created the request.
     */
    String VC_PRESENTATION_RESULT_URL = "oidcVcPresentationResult";
    /**
     * Oidc VC credential type url path segment.
     */
    String VC_CREDENTIAL_TYPE_URL = "oidcVcCredentialType";
    /**
     * Oidc VC credential offer url path segment.
     */
    String VC_CREDENTIAL_OFFER_URL = "oidcVcCredentialOffer";
    /**
     * Oidc VC credential offer transactions url path segment.
     */
    String VC_CREDENTIAL_OFFER_TRANSACTIONS_URL = "oidcVcCredentialOfferTransactions";
    /**
     * Oidc VC nonce url path segment.
     */
    String VC_NONCE_URL = "oidcVcNonce";
    /**
     * Oidc VC notification url path segment.
     */
    String VC_NOTIFICATION_URL = "oidcVcNotification";

    /**
     * Oidc VC deferred credential url path segment.
     */
    String VC_DEFERRED_CREDENTIAL_URL = "oidcVcDeferredCredential";
    /**
     * Oidc VC status list url path segment.
     */
    String VC_STATUS_LIST_URL = "oidcVcStatusList";

    /**
     * Oidc VC status list aggregation url path segment.
     */
    String VC_STATUS_LIST_AGGREGATION_URL = "oidcVcStatusListAggregation";
    /**
     * Credential error response: the credential request is invalid.
     * OpenID4VCI 1.0 defines its own error codes for the Credential Endpoint; the OAuth codes of the
     * token endpoint do not apply there.
     */
    String VC_ERROR_INVALID_CREDENTIAL_REQUEST = "invalid_credential_request";
    /**
     * Credential error response: the requested {@code credential_configuration_id} is unknown to the issuer.
     */
    String VC_ERROR_UNKNOWN_CREDENTIAL_CONFIGURATION = "unknown_credential_configuration";
    /**
     * Credential error response: the requested {@code credential_identifier} is unknown, that is, not among the
     * credential identifiers the token response returned.
     */
    String VC_ERROR_UNKNOWN_CREDENTIAL_IDENTIFIER = "unknown_credential_identifier";
    /**
     * Credential error response: the proof in the credential request is invalid.
     */
    String VC_ERROR_INVALID_PROOF = "invalid_proof";
    /**
     * Credential error response: the nonce in the proof is invalid or expired. A wallet that sees
     * this asks the nonce endpoint for a fresh nonce and retries, which is why it has to be
     * distinguishable from a proof that is wrong for any other reason.
     */
    String VC_ERROR_INVALID_NONCE = "invalid_nonce";
    /**
     * Credential error response: the issuer denies issuance of the requested credential.
     */
    String VC_ERROR_CREDENTIAL_REQUEST_DENIED = "credential_request_denied";
    /**
     * Credential error response: the {@code credential_response_encryption} parameters are invalid, or missing while
     * the issuer requires encrypted responses.
     */
    String VC_ERROR_INVALID_ENCRYPTION_PARAMETERS = "invalid_encryption_parameters";
    /**
     * Deferred credential error response: the {@code transaction_id} is unknown, expired, already used, or was not issued
     * to the client and user of the access token.
     */
    String VC_ERROR_INVALID_TRANSACTION_ID = "invalid_transaction_id";
    /**
     * Notification error response: the {@code notification_id} is unknown, expired or not the caller's.
     */
    String VC_ERROR_INVALID_NOTIFICATION_ID = "invalid_notification_id";
    /**
     * Notification error response: the notification request is missing a parameter or is otherwise malformed.
     */
    String VC_ERROR_INVALID_NOTIFICATION_REQUEST = "invalid_notification_request";
    /**
     * Oidc pushed authorization request url path segment url.
     */
    String PUSHED_AUTHORIZE_URL = "oidcPushAuthorize";
    /**
     * Challenge endpoint url path segment, where clients fetch challenges for their client attestation proofs of
     * possession.
     */
    String CLIENT_ATTESTATION_CHALLENGE_URL = "oidcAttestationChallenge";
    /**
     * Error response: the client attestation proof of possession does not carry an expected server-provided challenge.
     */
    String USE_ATTESTATION_CHALLENGE = "use_attestation_challenge";
    /**
     * Response header that carries a fresh challenge for client attestation proofs of possession.
     */
    String HEADER_CLIENT_ATTESTATION_CHALLENGE = "OAuth-Client-Attestation-Challenge";
    /**
     * JWKS Endpoint url.
     */
    String JWKS_URL = "jwks";
    /**
     * Revocation Endpoint url.
     */
    String REVOCATION_URL = "revoke";
    /**
     * Registration endpoint URL.
     */
    String REGISTRATION_URL = "register";
    /**
     * Registration endpoint URL to issue initial access tokens.
     */
    String REGISTRATION_INITIAL_TOKEN_URL = "initToken";
    /**
     * The registration scope assigned to the initial access token,
     * required to register clients.
     */
    String CLIENT_REGISTRATION_SCOPE = OAuth20Constants.CLIENT_REGISTRATION_SCOPE;
    /**
     * The registration scope assigned to an access token,
     * required to register client JWKS.
     */
    String CLIENT_JWKS_REGISTRATION_SCOPE = "client_jwks_registration_scope";
    /**
     * Client configuration endpoint URL.
     */
    String CLIENT_CONFIGURATION_URL = "clientConfig";
    /**
     * The introspection url.
     */
    String INTROSPECTION_URL = "introspect";
    /**
     * Indicates authentication is required and could not be performed.
     */
    String LOGIN_REQUIRED = "login_required";
    /**
     * The confirm/consent view.
     */
    String CONFIRM_VIEW = "oidcConfirmView";
    /**
     * The CIBA verification view.
     */
    String CIBA_VERIFICATION_VIEW = "oidcCibaVerificationView";
    /**
     * Rel value for webfinger protocol.
     */
    String WEBFINGER_REL = "http://openid.net/specs/connect/1.0/issuer";
    /**
     * .well-known path url.
     */
    String WELL_KNOWN_URL = ".well-known";
    /**
     * .well-known/openid-configuration path url.
     */
    String WELL_KNOWN_OPENID_CONFIGURATION_URL = WELL_KNOWN_URL + "/openid-configuration";
    /**
     * .well-known/openid-federation path url.
     */
    String WELL_KNOWN_OPENID_FEDERATION_URL = WELL_KNOWN_URL + "/openid-federation";
    /**
     * .well-known/openid-credential-issuer path url.
     */
    String WELL_KNOWN_OPENID_CREDENTIAL_ISSUER_URL = WELL_KNOWN_URL + "/openid-credential-issuer";
    /**
     * .well-known/jwt-vc-issuer path url, the JWT VC Issuer Metadata of SD-JWT VC.
     */
    String WELL_KNOWN_JWT_VC_ISSUER_URL = WELL_KNOWN_URL + "/jwt-vc-issuer";
    /**
     * .well-known/oauth-authorization-server path url.
     */
    String WELL_KNOWN_OAUTH_AUTHORIZATION_SERVER_URL = WELL_KNOWN_URL + "/oauth-authorization-server";
    /**
     * /fetch federation URL.
     */
    String FETCH_FEDERATION_URL = "/fetch";
    /**
     * /list federation URL.
     */
    String LIST_FEDERATION_URL = "/list";
    /**
     * Federation historical keys URL.
     */
    String HISTORICAL_KEYS_FEDERATION_URL = "/federation_historical_keys";
    /**
     * Federation historical keys content type.
     */
    MediaType HISTORICAL_KEYS_CONTENT_TYPE = new MediaType("application", "jwk-set+jwt");
    /**
     * Federation trust mark endpoint URL.
     */
    String TRUST_MARK_FEDERATION_URL = "/federation_trust_mark";
    /**
     * Federation trust mark status endpoint URL.
     */
    String TRUST_MARK_STATUS_FEDERATION_URL = "/federation_trust_mark_status";
    /**
     * Federation trust marked entities listing endpoint URL.
     */
    String TRUST_MARK_LIST_FEDERATION_URL = "/federation_trust_mark_list";
    /**
     * Trust mark content type.
     */
    MediaType TRUST_MARK_CONTENT_TYPE = new MediaType("application", "trust-mark+jwt");
    /**
     * Trust mark status response content type.
     */
    MediaType TRUST_MARK_STATUS_RESPONSE_CONTENT_TYPE = new MediaType("application", "trust-mark-status-response+jwt");

    /**
     * Federation resolve endpoint URL.
     */
    String RESOLVE_FEDERATION_URL = "/resolve";

    /**
     * Resolve response content type.
     */
    MediaType RESOLVE_RESPONSE_CONTENT_TYPE = new MediaType("application", "resolve-response+jwt");
    /**
     * Scope assigned to access token internally
     * to access client config urls and look up relying parties.
     */
    String CLIENT_CONFIGURATION_SCOPE = OAuth20Constants.CLIENT_CONFIGURATION_SCOPE;
    /**
     * Authenticator used to verify access using private key jwts.
     */
    String CAS_OAUTH_CLIENT_PRIVATE_KEY_JWT_AUTHN = "ClientPrivateKeyJwtClient";
    /**
     * Authenticator used to verify clients by their client attestation.
     */
    String CAS_OAUTH_CLIENT_ATTESTATION_AUTHN = "ClientAttestationClient";
    /**
     * This is a standard label for a custom scope which will have a scope name.
     * This should not be added to StandardScopes enumeration because it isn't standard.
     */
    String CUSTOM_SCOPE_TYPE = "custom";
    /**
     * JWT content type.
     */
    String CONTENT_TYPE_JWT = "application/jwt";
    /**
     * Entity statement content type.
     */
    MediaType ENTITY_STATEMENT_CONTENT_TYPE = new MediaType("application", "entity-statement+jwt");
    /**
     * The post logout redirect uri.
     */
    String POST_LOGOUT_REDIRECT_URI = "post_logout_redirect_uri";
    /**
     * Verifiable credentials nonce.
     */
    String C_NONCE = "c_nonce";
    /**
     * Verifiable credentials nonce expiration.
     */
    String C_NONCE_EXPIRES_IN = "c_nonce_expires_in";
    /**
     * Unsupported parameter error.
     */
    String UNSUPPORTED_PARAMETER = "unsupported_parameter";

    /**
     * Standard openid connect scopes.
     */
    @Getter
    @RequiredArgsConstructor
    enum StandardScopes {

        /**
         * OpenId scope.
         */
        OPENID("openid"),
        /**
         * address scope.
         */
        ADDRESS("address"),
        /**
         * email scope.
         */
        EMAIL("email"),
        /**
         * profile scope.
         */
        PROFILE("profile"),
        /**
         * assurance scope.
         * An extension of OpenID Connect for providing Relying Parties with Verified Claims about End-Users.
         */
        ASSURANCE("assurance"),
        /**
         * When this scope is present on the authorization request, and the
         * code is exchanged for tokens, a new device_secret will be returned.
         * This is relevant for native SSO and native app authorization flows.
         */
        DEVICE_SSO("device_sso"),
        /**
         * phone scope.
         */
        PHONE("phone"),
        /**
         * offline_access scope.
         */
        OFFLINE_ACCESS("offline_access");

        private final String scope;
        
        public String getFriendlyName() {
            return WordUtils.capitalize(this.scope.replace('_', ' '));
        }
    }
    
}
