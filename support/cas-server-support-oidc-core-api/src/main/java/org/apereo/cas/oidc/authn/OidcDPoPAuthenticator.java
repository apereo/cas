package org.apereo.cas.oidc.authn;

import org.apereo.cas.audit.AuditableContext;
import org.apereo.cas.audit.AuditableExecution;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.oidc.discovery.OidcServerDiscoverySettings;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.ServicesManager;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.util.OAuth20Utils;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jwt.SignedJWT;
import com.nimbusds.oauth2.sdk.dpop.JWKThumbprintConfirmation;
import com.nimbusds.oauth2.sdk.dpop.verifiers.DPoPIssuer;
import com.nimbusds.oauth2.sdk.dpop.verifiers.DPoPTokenRequestVerifier;
import com.nimbusds.oauth2.sdk.id.ClientID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jooq.lambda.Unchecked;
import org.pac4j.core.context.CallContext;
import org.pac4j.core.context.WebContext;
import org.pac4j.core.credentials.Credentials;
import org.pac4j.core.credentials.authenticator.Authenticator;
import org.pac4j.core.profile.CommonProfile;

import java.net.URI;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * This is {@link OidcDPoPAuthenticator}.
 *
 * @author Misagh Moayyed
 * @since 6.6.0
 */
@RequiredArgsConstructor
@Slf4j
public class OidcDPoPAuthenticator implements Authenticator {
    private static final String AUTHENTICATION_METHOD_NONE = "none";

    protected final OidcServerDiscoverySettings oidcServerDiscoverySettings;

    protected final ServicesManager servicesManager;

    protected final AuditableExecution registeredServiceAccessStrategyEnforcer;

    protected final CasConfigurationProperties casProperties;

    @Override
    public Optional<Credentials> validate(final CallContext callContext, final Credentials credentials) {
        val webContext = callContext.webContext();
        return webContext.getRequestHeader(OAuth20Constants.DPOP)
            .flatMap(Unchecked.function(proof -> validateAccessToken(credentials, webContext, proof)));
    }

    protected Optional<Credentials> validateAccessToken(final Credentials credentials, final WebContext webContext,
                                                        final String dPopProof) throws Throwable {
        val clientId = webContext.getRequestParameter(OAuth20Constants.CLIENT_ID).orElseThrow();
        val registeredService = (OidcRegisteredService)
            OAuth20Utils.getRegisteredOAuthServiceByClientId(servicesManager, clientId);
        if (registeredService == null || !isPublicClient(registeredService)) {
            LOGGER.debug("Client [{}] is not a public client and is not authenticated by its DPoP proof", clientId);
            return Optional.empty();
        }
        val audit = AuditableContext.builder()
            .registeredService(registeredService)
            .build();
        val accessResult = registeredServiceAccessStrategyEnforcer.execute(audit);
        accessResult.throwExceptionIfNeeded();
        val confirmation = verifyProofOfPossession(webContext, dPopProof, clientId);
        return buildUserProfile(credentials, dPopProof, clientId, confirmation);
    }

    protected JWKThumbprintConfirmation verifyProofOfPossession(final WebContext webContext,
                                                                final String dPopProof,
                                                                final String clientId) throws Throwable {
        val algorithms = oidcServerDiscoverySettings.getDPopSigningAlgValuesSupported()
            .stream()
            .map(JWSAlgorithm::parse)
            .collect(Collectors.toSet());
        val seconds = Beans.newDuration(casProperties.getAuthn().getOidc().getCore().getSkew()).toSeconds();
        val endpointURI = new URI(webContext.getRequestURL());
        val verifier = new DPoPTokenRequestVerifier(algorithms, endpointURI, seconds, null);
        val signedProof = getSignedProofOfPosessionJwt(dPopProof);
        val dPopIssuer = new DPoPIssuer(new ClientID(clientId));
        return verifier.verify(dPopIssuer, signedProof, null);
    }

    /**
     * Only a public client, which has no secret and no token endpoint authentication method other than {@code none},
     * may be authenticated by its DPoP proof: the proof is signed with a key of the client's own choosing, so it proves
     * nothing about the client. Any other client must authenticate as it is registered to.
     *
     * @param registeredService the client named by the request
     * @return true when the client is public
     */
    protected boolean isPublicClient(final OidcRegisteredService registeredService) {
        val authenticationMethod = registeredService.getTokenEndpointAuthenticationMethod();
        return !OAuth20Utils.doesServiceNeedAuthentication(registeredService)
            && (StringUtils.isBlank(authenticationMethod) || Strings.CI.equals(authenticationMethod, AUTHENTICATION_METHOD_NONE));
    }

    /**
     * Build the profile of the public client from the verified proof. The profile records the proof and the thumbprint
     * of its key, from which the issued token is bound to that key, and nothing else of the proof: its claims are
     * whatever the client wants, and a claim such as {@code client_id} would otherwise stand in for the client.
     *
     * @param credentials  the credentials
     * @param dPopProof    the verified proof
     * @param clientId     the client
     * @param confirmation the thumbprint of the proof's key
     * @return the credentials with the profile
     * @throws Throwable when the profile cannot be built
     */
    protected Optional<Credentials> buildUserProfile(final Credentials credentials, final String dPopProof,
                                                     final String clientId, final JWKThumbprintConfirmation confirmation) throws Throwable {
        val userProfile = new CommonProfile(true);
        userProfile.setId(clientId);
        userProfile.addAttribute(OAuth20Constants.DPOP, dPopProof);
        userProfile.addAttribute(OAuth20Constants.DPOP_CONFIRMATION, confirmation.getValue().toString());
        credentials.setUserProfile(userProfile);
        return Optional.of(credentials);
    }

    protected SignedJWT getSignedProofOfPosessionJwt(final String dPopProof) throws Throwable {
        return SignedJWT.parse(dPopProof);
    }
}
