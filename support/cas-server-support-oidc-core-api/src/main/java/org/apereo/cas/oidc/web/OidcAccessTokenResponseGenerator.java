package org.apereo.cas.oidc.web;

import module java.base;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20AccessTokenResponseResult;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20DefaultAccessTokenResponseGenerator;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.idtoken.IdTokenGenerationContext;
import org.apereo.cas.ticket.idtoken.OidcIdToken;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshToken;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.jose4j.jwt.NumericDate;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;

/**
 * This is {@link OidcAccessTokenResponseGenerator}.
 *
 * @author Misagh Moayyed
 * @since 5.0.0
 */
@Slf4j
public class OidcAccessTokenResponseGenerator extends OAuth20DefaultAccessTokenResponseGenerator<OidcConfigurationContext> {

    public OidcAccessTokenResponseGenerator(final ObjectProvider<OidcConfigurationContext> oidcConfigurationContext) {
        super(oidcConfigurationContext);
    }

    @Override
    protected String encodeOAuthToken(final OAuth20Token accessToken,
                                      final OAuth20AccessTokenResponseResult result) {
        val oidcRegisteredService = Optional.ofNullable(result.getRegisteredService())
            .filter(OidcRegisteredService.class::isInstance)
            .map(OidcRegisteredService.class::cast);
        val oidcIssuer = configurationContext.getObject().getIssuerService().determineIssuer(oidcRegisteredService);
        val cipher = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext.getObject(), result, accessToken, oidcIssuer);
        return cipher.encode(accessToken.getId(), new Object[]{accessToken, result});
    }

    @Override
    protected Map<String, Object> getAccessTokenResponseModel(final OAuth20AccessTokenResponseResult result) {
        if (result.getGrantType() == OAuth20GrantTypes.TOKEN_EXCHANGE && result.getRequestedTokenType() == OAuth20TokenExchangeTypes.ID_TOKEN) {
            return buildIdTokenResponseModelForTokenExchange(result);
        }
        val accessToken = result.getGeneratedToken().getAccessToken();
        val model = super.getAccessTokenResponseModel(result);

        if (result.getGrantType() == OAuth20GrantTypes.TOKEN_EXCHANGE) {
            buildResponseModelForTokenExchange(result, model);
        } else {
            accessToken.map(at -> resolveToken(at, OAuth20AccessToken.class))
                .ifPresent(token -> {
                    if (result.getRegisteredService() instanceof OidcRegisteredService
                        && !token.getScopes().contains(OidcConstants.CLIENT_REGISTRATION_SCOPE)) {
                        collectIdToken(result, token, model);
                    }
                });
        }
        return model;
    }

    /**
     * Complete the response of a token exchange that issues an access token. Native SSO, which exchanges an ID token, also
     * returns an ID token when the {@code openid} scope is granted (OpenID Connect Native SSO for Mobile Apps 1.0,
     * section 4.4).
     *
     * @param result the result
     * @param model  the response model
     */
    protected void buildResponseModelForTokenExchange(final OAuth20AccessTokenResponseResult result, final Map<String, Object> model) {
        model.put(OAuth20Constants.ISSUED_TOKEN_TYPE, result.getRequestedTokenType().getType());
        if (result.getSubjectTokenType() == OAuth20TokenExchangeTypes.ID_TOKEN && model.containsKey(OAuth20Constants.ACCESS_TOKEN)) {
            result.getGeneratedToken().getAccessToken()
                .map(token -> resolveToken(token, OAuth20AccessToken.class))
                .filter(token -> token.getScopes().contains(OidcConstants.StandardScopes.OPENID.getScope()))
                .ifPresent(token -> collectIdToken(result, token, model));
        }
    }

    /**
     * Build the response of a token exchange that issues an ID token (RFC 8693, section 2.2.1): the ID token is the issued
     * token, carried in {@code access_token} with the token type {@code N_A}, as it is not an access token, and its own
     * lifetime. The access token it is generated from is not issued, so the ID token carries no access token hash, and
     * the request is refused when no ID token can be issued, without the {@code openid} scope.
     *
     * @param result the result
     * @return the response model
     */
    protected Map<String, Object> buildIdTokenResponseModelForTokenExchange(final OAuth20AccessTokenResponseResult result) {
        val accessToken = result.getGeneratedToken().getAccessToken()
            .map(token -> resolveToken(token, OAuth20AccessToken.class))
            .orElseThrow(() -> new OAuth20InvalidRequestException("No token is issued for the token exchange"));
        val idToken = FunctionUtils.doUnchecked(() -> configurationContext.getObject().getIdTokenGeneratorService().generate(
            IdTokenGenerationContext.builder()
                .accessToken(accessToken)
                .userProfile(result.getUserProfile())
                .responseType(OAuth20ResponseTypes.ID_TOKEN)
                .grantType(result.getGrantType())
                .registeredService((OAuthRegisteredService) result.getRegisteredService())
                .build()));
        if (idToken == null) {
            throw new OAuth20InvalidRequestException("An ID token cannot be issued without the %s scope"
                .formatted(OidcConstants.StandardScopes.OPENID.getScope()));
        }
        val model = new LinkedHashMap<String, Object>();
        model.put(OAuth20Constants.ACCESS_TOKEN, idToken.token());
        model.put(OAuth20Constants.ISSUED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());
        model.put(OAuth20Constants.TOKEN_TYPE, OAuth20Constants.TOKEN_TYPE_NOT_APPLICABLE);
        val expiresIn = FunctionUtils.doUnchecked(() -> idToken.claims().getExpirationTime().getValue() - NumericDate.now().getValue());
        model.put(OAuth20Constants.EXPIRES_IN, Math.max(0L, expiresIn));
        if (!accessToken.getScopes().isEmpty()) {
            model.put(OAuth20Constants.SCOPE, String.join(" ", accessToken.getScopes()));
        }
        return model;
    }

    protected void collectIdToken(final OAuth20AccessTokenResponseResult result,
                                  final OAuth20AccessToken token,
                                  final Map<String, Object> model) {
        val idToken = generateIdToken(result, token, (String) model.get(OAuth20Constants.ACCESS_TOKEN));
        if (idToken != null) {
            val idTokenValue = idToken.token();
            LOGGER.debug("Generated ID token [{}] based on grant type [{}]", idTokenValue, result.getGrantType());
            FunctionUtils.doIfNotBlank(idTokenValue, v -> model.put(OidcConstants.ID_TOKEN, v));
            FunctionUtils.doIfNotBlank(idToken.deviceSecret(), v -> model.put(OidcConstants.DEVICE_SECRET, v));
        }
    }

    protected OidcIdToken generateIdToken(final OAuth20AccessTokenResponseResult result,
                                          final OAuth20AccessToken accessToken,
                                          @Nullable final String encodedAccessToken) {
        return FunctionUtils.doUnchecked(() -> {
            val refreshToken = result.getGeneratedToken().getRefreshToken().orElse(null);
            var idTokenContext = IdTokenGenerationContext
                .builder()
                .accessToken(accessToken)
                .userProfile(result.getUserProfile())
                .responseType(result.getResponseType())
                .grantType(result.getGrantType())
                .registeredService((OAuthRegisteredService) result.getRegisteredService())
                .refreshToken(resolveToken(refreshToken, OAuth20RefreshToken.class))
                .encodedAccessToken(encodedAccessToken)
                .cibaRequestId(result.getCibaRequestId())
                .deviceSecret(result.getDeviceSecret())
                .build();
            LOGGER.debug("Generating ID token for access token [{}]", accessToken.getId());
            return configurationContext.getObject().getIdTokenGeneratorService().generate(idTokenContext);
        });
    }
}

