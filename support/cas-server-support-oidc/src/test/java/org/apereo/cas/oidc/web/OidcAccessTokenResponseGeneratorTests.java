package org.apereo.cas.oidc.web;

import module java.base;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.web.response.accesstoken.OAuth20TokenGeneratedResult;
import org.apereo.cas.support.oauth.web.response.accesstoken.OAuth20TokenHashGenerator;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20AccessTokenResponseResult;
import lombok.val;
import org.jose4j.jws.AlgorithmIdentifiers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * This is {@link OidcAccessTokenResponseGeneratorTests}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@Tag("OIDC")
class OidcAccessTokenResponseGeneratorTests extends AbstractOidcTests {
    @Test
    void verifyTokenChangeForIdToken() throws Throwable {
        val accessToken = getAccessToken();

        val registeredService = getOidcRegisteredService().setEncryptIdToken(false);
        val token = OAuth20TokenGeneratedResult
            .builder()
            .accessToken(accessToken)
            .refreshToken(getRefreshToken())
            .registeredService(registeredService)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .build();


        val profile = new DefaultOAuth20UserProfile("casuser");

        val result = OAuth20AccessTokenResponseResult.builder()
            .service(RegisteredServiceTestUtils.getService())
            .registeredService(registeredService)
            .casProperties(casProperties)
            .generatedToken(token)
            .userProfile(profile)
            .requestedTokenType(OAuth20TokenExchangeTypes.ID_TOKEN)
            .grantType(OAuth20GrantTypes.TOKEN_EXCHANGE)
            .responseType(OAuth20ResponseTypes.CODE)
            .build();

        val modelAndView = oidcAccessTokenResponseGenerator.generate(result);
        assertNotNull(modelAndView);
        val modelMap = modelAndView.getModelMap();
        assertFalse(modelMap.containsKey(OidcConstants.ID_TOKEN));
        assertEquals(OAuth20Constants.TOKEN_TYPE_NOT_APPLICABLE, modelMap.get(OAuth20Constants.TOKEN_TYPE));
        assertEquals(OAuth20TokenExchangeTypes.ID_TOKEN.getType(), modelMap.get(OAuth20Constants.ISSUED_TOKEN_TYPE));
        val claims = oidcTokenSigningAndEncryptionService.decode(modelMap.get(OAuth20Constants.ACCESS_TOKEN).toString(), Optional.of(registeredService));
        assertEquals(registeredService.getClientId(), claims.getStringClaimValue(OAuth20Constants.CLIENT_ID));
        assertFalse(claims.hasClaim(OidcConstants.CLAIM_AT_HASH));
        val expiresIn = (Long) modelMap.get(OAuth20Constants.EXPIRES_IN);
        assertTrue(expiresIn > 0 && expiresIn <= claims.getExpirationTime().getValue() - claims.getIssuedAt().getValue());

        when(accessToken.getScopes()).thenReturn(Set.of(OidcConstants.StandardScopes.PROFILE.getScope()));
        assertThrows(OAuth20InvalidRequestException.class, () -> oidcAccessTokenResponseGenerator.generate(result));
    }

    @Test
    void verifyDeviceSecretForNativeSso() throws Throwable {
        val accessToken = getAccessToken();
        when(accessToken.getScopes()).thenReturn(Set.of(
            OidcConstants.StandardScopes.OPENID.getScope(),
            OidcConstants.StandardScopes.DEVICE_SSO.getScope()));

        val registeredService = getOidcRegisteredService();
        val token = OAuth20TokenGeneratedResult
            .builder()
            .accessToken(accessToken)
            .refreshToken(getRefreshToken())
            .registeredService(registeredService)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .build();


        val profile = new DefaultOAuth20UserProfile("casuser");

        val result = OAuth20AccessTokenResponseResult.builder()
            .service(RegisteredServiceTestUtils.getService())
            .registeredService(registeredService)
            .casProperties(casProperties)
            .generatedToken(token)
            .userProfile(profile)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .responseType(OAuth20ResponseTypes.CODE)
            .build();

        val modelAndView = oidcAccessTokenResponseGenerator.generate(result);
        assertNotNull(modelAndView);
        val modelMap = modelAndView.getModelMap();
        assertTrue(modelMap.containsKey(OAuth20Constants.ACCESS_TOKEN));
        assertTrue(modelMap.containsKey(OAuth20Constants.TOKEN_TYPE));
        assertTrue(modelMap.containsKey(OidcConstants.ID_TOKEN));
        assertTrue(modelMap.containsKey(OidcConstants.DEVICE_SECRET));

        val idToken = modelMap.get(OidcConstants.ID_TOKEN).toString();
        val claims = oidcTokenSigningAndEncryptionService.decode(idToken, Optional.of(registeredService));
        assertNotNull(claims);
        assertTrue(claims.hasClaim(OidcConstants.DS_HASH));
        assertTrue(claims.hasClaim(OidcConstants.CLAIM_SESSION_REF));
    }

    @Test
    void verifyAccessTokenResponseAsCode() throws Throwable {
        val registeredService = getOidcRegisteredService();
        val token = OAuth20TokenGeneratedResult
            .builder()
            .accessToken(getAccessToken())
            .refreshToken(getRefreshToken())
            .registeredService(registeredService)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .build();


        val profile = new DefaultOAuth20UserProfile("casuser");

        val result = OAuth20AccessTokenResponseResult.builder()
            .service(RegisteredServiceTestUtils.getService())
            .registeredService(registeredService)
            .casProperties(casProperties)
            .generatedToken(token)
            .userProfile(profile)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .responseType(OAuth20ResponseTypes.CODE)
            .build();

        val modelAndView = oidcAccessTokenResponseGenerator.generate(result);
        assertNotNull(modelAndView);
        val modelMap = modelAndView.getModelMap();
        assertTrue(modelMap.containsKey(OAuth20Constants.ACCESS_TOKEN));
        assertTrue(modelMap.containsKey(OAuth20Constants.SCOPE));
        assertTrue(modelMap.containsKey(OAuth20Constants.EXPIRES_IN));
        assertTrue(modelMap.containsKey(OAuth20Constants.TOKEN_TYPE));
    }

    @Test
    void verifyAccessTokenResponseForDeviceCode() throws Throwable {
        val devCode = deviceTokenFactory.createDeviceCode(RegisteredServiceTestUtils.getService(), List.of());

        val token = OAuth20TokenGeneratedResult.builder()
            .registeredService(getOidcRegisteredService())
            .responseType(OAuth20ResponseTypes.DEVICE_CODE)
            .deviceCode(devCode.getId())
            .userCode(deviceUserCodeFactory.createDeviceUserCode(devCode.getService()).getId())
            .build();


        val profile = new DefaultOAuth20UserProfile("casuser");

        val result = OAuth20AccessTokenResponseResult.builder()
            .service(RegisteredServiceTestUtils.getService())
            .registeredService(getOidcRegisteredService())
            .casProperties(casProperties)
            .generatedToken(token)
            .responseType(OAuth20ResponseTypes.DEVICE_CODE)
            .userProfile(profile)
            .build();

        val mv = oidcAccessTokenResponseGenerator.generate(result);
        assertNotNull(mv);
        val modelMap = mv.getModelMap();

        assertTrue(modelMap.containsKey(OAuth20Constants.DEVICE_VERIFICATION_URI));
        assertTrue(modelMap.containsKey(OAuth20Constants.DEVICE_USER_CODE));
        assertTrue(modelMap.containsKey(OAuth20Constants.DEVICE_CODE));
        assertTrue(modelMap.containsKey(OAuth20Constants.DEVICE_INTERVAL));
    }

    @Test
    void verifyAccessTokenHashMatchesReturnedAccessToken() throws Throwable {
        val clientId = UUID.randomUUID().toString();
        val accessToken = getAccessToken(clientId);
        val registeredService = getOidcRegisteredService(clientId);
        registeredService.setJwtAccessToken(true);
        registeredService.setIdTokenSigningAlg(AlgorithmIdentifiers.RSA_USING_SHA256);
        servicesManager.save(registeredService);

        val token = OAuth20TokenGeneratedResult
            .builder()
            .accessToken(accessToken)
            .registeredService(registeredService)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .build();
        val profile = new DefaultOAuth20UserProfile("casuser");
        val result = OAuth20AccessTokenResponseResult.builder()
            .service(RegisteredServiceTestUtils.getService())
            .registeredService(registeredService)
            .casProperties(casProperties)
            .generatedToken(token)
            .userProfile(profile)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .responseType(OAuth20ResponseTypes.CODE)
            .build();

        val modelMap = oidcAccessTokenResponseGenerator.generate(result).getModelMap();
        val claims = oidcTokenSigningAndEncryptionService.decode(modelMap.get(OidcConstants.ID_TOKEN).toString(), Optional.of(registeredService));
        val expectedHash = OAuth20TokenHashGenerator.builder()
            .token(modelMap.get(OAuth20Constants.ACCESS_TOKEN).toString())
            .registeredService(registeredService)
            .algorithm(registeredService.getIdTokenSigningAlg())
            .build()
            .generate();
        assertEquals(expectedHash, claims.getClaimValue(OidcConstants.CLAIM_AT_HASH, String.class));
    }
}
