package org.apereo.cas.support.oauth.web.response.accesstoken;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.services.DefaultRegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20AccessTokenResponseResult;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.token.JwtBuilder;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import lombok.val;
import org.jose4j.jwe.ContentEncryptionAlgorithmIdentifiers;
import org.jose4j.jwt.JwtClaims;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * This is {@link OAuth20JwtAccessTokenEncoderTests}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@Tag("OAuthToken")
class OAuth20JwtAccessTokenEncoderTests {

    @Nested
    class CipherEnabled extends AbstractOAuth20Tests {
        @Test
        void verifyAccessTokenIdEncodingAsJwtWithTokenResult() {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val tokenResult = OAuth20AccessTokenResponseResult
                .builder()
                .registeredService(registeredService)
                .service(accessToken.getService())
                .grantType(OAuth20GrantTypes.TOKEN_EXCHANGE)
                .requestedTokenType(OAuth20TokenExchangeTypes.JWT)
                .build();
            var encoder = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, tokenResult, accessToken, UUID.randomUUID().toString());
            var encodedAccessToken = encoder.encode(accessToken.getId());
            assertNotNull(encodedAccessToken);
            var decoded = OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(encodedAccessToken);
            assertNotNull(decoded);
            assertEquals(accessToken.getId(), decoded);
            
            encoder = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, tokenResult, accessToken);
            encodedAccessToken = encoder.encode(accessToken.getId());
            decoded = OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(encodedAccessToken);
            assertEquals(accessToken.getId(), decoded);
        }
        
        @Test
        void verifyAccessTokenIdEncodingAsJwtWithoutServiceKeys() {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val encoder = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken);
            val encodedAccessToken = encoder.encode(accessToken.getId());
            assertNotNull(encodedAccessToken);
            val decoded = OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(encodedAccessToken);
            assertNotNull(decoded);
            assertEquals(accessToken.getId(), decoded);
        }

        @Test
        void verifyAccessTokenIdEncodingAsJwtWithServiceKeys() {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithKeys(accessToken);
            val encoder = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken);
            val encodedAccessToken = encoder.encode(accessToken.getId());
            assertNotNull(encodedAccessToken);
            val decoded = OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(encodedAccessToken);
            assertNotNull(decoded);
            assertEquals(accessToken.getId(), decoded);
        }

        @Test
        void verifyAccessTokenIdEncodingAsJwtWithServiceKeysSigningOnly() throws Throwable {
            val accessToken = getAccessToken();
            when(accessToken.getResponseType()).thenReturn(OAuth20ResponseTypes.TOKEN_IDTOKEN);
            val registeredService = getRegisteredServiceForJwtAccessTokenWithKeys(accessToken, true, false);
            val encoder = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken);
            val encodedAccessToken = encoder.encode(accessToken.getId());
            assertNotNull(encodedAccessToken);
            val claims = JwtBuilder.parse(encodedAccessToken);
            assertNotNull(claims.getStringClaim(OAuth20Constants.GRANT_TYPE));
            assertNotNull(claims.getStringClaim(OAuth20Constants.RESPONSE_TYPE));
        }

        @Test
        void verifyRequestedResourcesAreAddedToAudience() throws Throwable {
            val accessToken = getAccessToken();
            val resource = "https://api.example.org/";
            when(accessToken.getResources()).thenReturn(Set.of(resource));
            val registeredService = getRegisteredServiceForJwtAccessTokenWithKeys(accessToken, true, false);
            val encodedAccessToken = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken)
                .encode(accessToken.getId());
            val claims = JwtBuilder.parse(encodedAccessToken);

            assertEquals(Set.of(accessToken.getClientId(), resource), new HashSet<>(claims.getStringListClaim("aud")));

            val exchangeAudience = List.of("https://backend.example.org/", "urn:example:backend");
            when(accessToken.getAudience()).thenReturn(new LinkedHashSet<>(exchangeAudience));
            val tokenResult = OAuth20AccessTokenResponseResult
                .builder()
                .registeredService(registeredService)
                .service(accessToken.getService())
                .grantType(OAuth20GrantTypes.TOKEN_EXCHANGE)
                .requestedTokenType(OAuth20TokenExchangeTypes.JWT)
                .build();
            val exchangedToken = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, tokenResult, accessToken)
                .encode(accessToken.getId());
            assertEquals(Set.copyOf(exchangeAudience), Set.copyOf(JwtBuilder.parse(exchangedToken).getAudience()));
        }

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithoutKeys(final OAuth20AccessToken accessToken) {
            val registeredService = getRegisteredService(accessToken.getService().getId(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            return registeredService;
        }

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithKeys(final OAuth20AccessToken accessToken) {
            return getRegisteredServiceForJwtAccessTokenWithKeys(accessToken, true, true);
        }

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithKeys(final OAuth20AccessToken accessToken,
                                                                                     final boolean signingEnabled,
                                                                                     final boolean encryptionEnabled) {
            val registeredService = getRegisteredService(accessToken.getService().getId(), "secret", new LinkedHashSet<>());
            registeredService.setProperties(Map.of(
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_ENCRYPTION_ALG.getPropertyName(),
                new DefaultRegisteredServiceProperty(ContentEncryptionAlgorithmIdentifiers.AES_128_CBC_HMAC_SHA_256),
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_ENCRYPTION_ENABLED.getPropertyName(),
                new DefaultRegisteredServiceProperty(Boolean.toString(encryptionEnabled)),
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_SIGNING_ENABLED.getPropertyName(),
                new DefaultRegisteredServiceProperty(Boolean.toString(signingEnabled)),
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_ENCRYPTION_KEY.getPropertyName(),
                new DefaultRegisteredServiceProperty("1PbwSbnHeinpkZOSZjuSJ8yYpUrInm5aaV18J2Ar4rM"),
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_SIGNING_KEY.getPropertyName(),
                new DefaultRegisteredServiceProperty("szxK-5_eJjs-aUj-64MpUZ-GPPzGLhYPLGl0wrYjYNVAGva2P0lLe6UGKGM7k8dWxsOVGutZWgvmY3l5oVPO3w")
            ));
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            return registeredService;
        }
    }

    @Nested
    @TestPropertySource(properties = "cas.authn.oauth.access-token.crypto.enabled=false")
    class CipherDisabled extends AbstractOAuth20Tests {

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithoutKeys(final OAuth20AccessToken accessToken) {
            val registeredService = getRegisteredService(accessToken.getService().getId(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            return registeredService;
        }
        
        /**
         * A JWT access token that neither CAS nor the client signs or encrypts would be unsigned: it is not issued, and an
         * unsigned JWT presented as an access token is not accepted.
         */
        @Test
        void verifyUnsignedJwtAccessTokenIsRefused() {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val cipher = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken);
            assertThrows(IllegalStateException.class, () -> cipher.encode(accessToken.getId()));
            val unsigned = new PlainJWT(new JWTClaimsSet.Builder().jwtID(accessToken.getId()).build()).serialize();
            assertNull(OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(unsigned));
        }
    }

    @Nested
    @TestPropertySource(properties = "cas.authn.oauth.access-token.crypto.encryption-enabled=false")
    class SigningOnly extends AbstractOAuth20Tests {

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithoutKeys(final OAuth20AccessToken accessToken) {
            val registeredService = getRegisteredService(accessToken.getService().getId(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            return registeredService;
        }

        @Test
        void verifyAccessTokenIdEncodingWithSigningOnly() {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val encodedAccessToken1 = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken).encode(accessToken.getId());
            assertNotNull(encodedAccessToken1);
            assertFalse(JwtBuilder.isUnsigned(encodedAccessToken1));
            assertEquals(accessToken.getId(),
                OAuth20JwtAccessTokenEncoder.toDecodableCipher(configurationContext.getAccessTokenJwtBuilder()).decode(encodedAccessToken1));
        }

        @Test
        void verifyCertificateBoundAccessTokenCarriesThumbprint() throws Throwable {
            val thumbprint = "bwcK0esc3ACC3DB2Y5_lESsXE8o9ltc05O89jdN-dg2";
            val authentication = RegisteredServiceTestUtils.getAuthentication(RegisteredServiceTestUtils.getPrincipal("casuser"),
                Map.of(OAuth20Constants.X509_CERTIFICATE_DIGEST, List.of(thumbprint)));
            val accessToken = getAccessToken(authentication, RegisteredServiceTestUtils.CONST_TEST_URL, UUID.randomUUID().toString());
            when(accessToken.getAuthentication()).thenReturn(authentication);
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val encodedAccessToken = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken)
                .encode(accessToken.getId());
            val claims = JwtClaims.parse(JwtBuilder.parse(encodedAccessToken).toString());
            assertEquals(thumbprint, ((Map<?, ?>) claims.getClaimValue("cnf")).get("x5t#S256"));
        }
    }

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oauth.access-token.crypto.encryption-enabled=false",
        "cas.authn.oauth.access-token.create-as-jwt=true",
        "cas.authn.oauth.access-token.include-claims-in-jwt=false"
    })
    class NoClaimsInJwt extends AbstractOAuth20Tests {

        private OAuthRegisteredService getRegisteredServiceForJwtAccessTokenWithoutKeys(final OAuth20AccessToken accessToken) {
            val registeredService = getRegisteredService(accessToken.getService().getId(), UUID.randomUUID().toString(), new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            return registeredService;
        }

        @Test
        void verifyAccessTokenIdEncodingWithoutClaims() throws Throwable {
            val accessToken = getAccessToken();
            val registeredService = getRegisteredServiceForJwtAccessTokenWithoutKeys(accessToken);
            val encodedAccessToken = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService, accessToken).encode(accessToken.getId());
            assertNotNull(encodedAccessToken);
            val claims = JwtClaims.parse(JwtBuilder.parse(encodedAccessToken).toString());
            assertEquals(7, claims.getClaimNames().size());
            assertTrue(claims.hasClaim("sub"));
            assertTrue(claims.hasClaim("iss"));
            assertTrue(claims.hasClaim("aud"));
            assertTrue(claims.hasClaim("exp"));
            assertTrue(claims.hasClaim("iat"));
            assertTrue(claims.hasClaim("jti"));
            assertTrue(claims.hasClaim("client_id"));
        }
    }

}
