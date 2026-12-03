package org.apereo.cas.support.oauth.services;

import module java.base;
import org.apereo.cas.authentication.CoreAuthenticationTestUtils;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.serialization.JacksonObjectMapperFactory;
import lombok.val;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

/**
 * This is {@link DefaultRegisteredServiceOAuthTokenExchangePolicyTests}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Tag("OAuth")
class DefaultRegisteredServiceOAuthTokenExchangePolicyTests {
    private static final File JSON_FILE = new File(FileUtils.getTempDirectoryPath(), "RegisteredServiceOAuthTokenExchangePolicyTests.json");

    private static final ObjectMapper MAPPER = JacksonObjectMapperFactory.builder()
        .defaultTypingEnabled(true).build().toObjectMapper();

    @Test
    void verifyOperation() {
        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedAudience(CollectionUtils.wrapSet(".*"))
            .setAllowedTokenTypes(Set.of(".*access-token.*"))
            .setAllowedActorTokenTypes(Set.of(".*"))
            .setRequireActorToken(true)
            .setAllowRefreshTokenSubject(true)
            .setAllowedActorsAttribute("delegates")
            .setMaxTimeToLive("PT5M");
        assertTrue(policy.isTokenExchangeAllowed(new OAuthRegisteredService(), Set.of("resource"),
            Set.of("audience"), "access-token"));
        MAPPER.writeValue(JSON_FILE, policy);
        val strategyRead = MAPPER.readValue(JSON_FILE, DefaultRegisteredServiceOAuthTokenExchangePolicy.class);
        assertEquals(policy, strategyRead);
        assertTrue(strategyRead.requiresActorToken());
        assertEquals("PT5M", strategyRead.getMaxTimeToLive());
        assertFalse(new DefaultRegisteredServiceOAuthTokenExchangePolicy().requiresActorToken());
        assertTrue(strategyRead.allowsRefreshTokenSubject());
        assertFalse(new DefaultRegisteredServiceOAuthTokenExchangePolicy().allowsRefreshTokenSubject());
        assertEquals("delegates", strategyRead.getAllowedActorsAttribute());
    }

    @Test
    void verifyAllowedResources() {
        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedResources(Set.of("https://api\\.example\\.org/.+"));
        val service = new OAuthRegisteredService();
        assertTrue(policy.isTokenExchangeAllowed(service, Set.of("https://api.example.org/backend"), Set.of(), "access-token"));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of("https://api.example.org/backend", "https://other.example.org/"),
            Set.of(), "access-token"));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of("https://other.example.org/?https://api.example.org/backend"),
            Set.of(), "access-token"));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of("https://API.example.org/backend"), Set.of(), "access-token"));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of(), Set.of(), "access-token"));

        assertTrue(policy.isTargetAllowed(Set.of("https://api.example.org/backend"), Set.of()));
        assertFalse(policy.isTargetAllowed(Set.of("https://other.example.org/"), Set.of()));
        policy.setAllowedTokenTypes(Set.of("jwt"));
        assertTrue(policy.isTargetAllowed(Set.of("https://api.example.org/backend"), Set.of()));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of("https://api.example.org/backend"), Set.of(), "access-token"));
    }

    @Test
    void verifyAllowedSubjectAndActorClientIds() {
        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy();
        assertFalse(policy.isSubjectClientAllowed("client"));
        assertFalse(policy.isActorClientAllowed("client"));
        assertFalse(policy.definesAllowedAudience());

        policy.setAllowedSubjectClientIds(Set.of("client-\\d+")).setAllowedAudience(Set.of("https://api\\.example\\.org"));
        assertTrue(policy.isSubjectClientAllowed("client-1"));
        assertFalse(policy.isSubjectClientAllowed("CLIENT-1"));
        assertFalse(policy.isSubjectClientAllowed("client-1-other"));
        assertFalse(policy.isActorClientAllowed("client-1"));
        assertTrue(policy.definesAllowedAudience());

        policy.setAllowedActorClientIds(Set.of("actor-\\d+"));
        assertTrue(policy.isActorClientAllowed("actor-1"));
        assertFalse(policy.isActorClientAllowed("ACTOR-1"));
        assertFalse(policy.isActorClientAllowed("actor-1-other"));
        assertFalse(policy.isSubjectClientAllowed("actor-1"));

        assertTrue(policy.isActorTokenTypeAllowed("urn:openid:params:token-type:device-secret"));
        policy.setAllowedActorTokenTypes(Set.of("urn:ietf:params:oauth:token-type:access_token"));
        assertFalse(policy.isActorTokenTypeAllowed("urn:openid:params:token-type:device-secret"));
        assertTrue(policy.isActorTokenTypeAllowed("urn:ietf:params:oauth:token-type:access_token"));

        val jsonFile = new File(FileUtils.getTempDirectoryPath(), "%s.json".formatted(UUID.randomUUID()));
        MAPPER.writeValue(jsonFile, policy);
        assertEquals(policy, MAPPER.readValue(jsonFile, DefaultRegisteredServiceOAuthTokenExchangePolicy.class));
    }

    @Test
    void verifyPatternsMatchWholeValueIgnoringCase() {
        val service = new OAuthRegisteredService();
        val accessTokenType = "urn:ietf:params:oauth:token-type:access_token";
        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedAudience(Set.of("https://api\\.example\\.org"))
            .setAllowedTokenTypes(Set.of("urn:ietf:params:oauth:token-type:jwt"))
            .setAllowedActorTokenTypes(Set.of(accessTokenType))
            .setRequiredActorTokenAttributes(Map.of("memberOf", List.of("admin")));

        assertTrue(policy.isTargetAllowed(Set.of(), Set.of("https://API.example.org")));
        assertFalse(policy.isTargetAllowed(Set.of(), Set.of("https://api.example.org.evil.com")));
        assertFalse(policy.isTargetAllowed(Set.of(), Set.of("https://api.example.org", "https://other.example.org")));
        assertFalse(policy.isTargetAllowed(Set.of(), Set.of()));

        assertTrue(policy.isTokenExchangeAllowed(service, Set.of(), Set.of("https://api.example.org"), "URN:ietf:params:oauth:token-type:JWT"));
        assertFalse(policy.isTokenExchangeAllowed(service, Set.of(), Set.of("https://api.example.org"), "urn:ietf:params:oauth:token-type:jwt-other"));
        assertTrue(policy.isActorTokenTypeAllowed("urn:ietf:params:oauth:token-type:ACCESS_TOKEN"));
        assertFalse(policy.isActorTokenTypeAllowed("urn:ietf:params:oauth:token-type:access_token-other"));

        val subject = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal(UUID.randomUUID().toString()));
        for (val memberOf : List.of("admin", "ADMIN", "not-admin")) {
            val actor = CoreAuthenticationTestUtils.getAuthentication(
                CoreAuthenticationTestUtils.getPrincipal(UUID.randomUUID().toString(), Map.of("memberOf", List.of(memberOf))));
            assertEquals(!"not-admin".equals(memberOf), policy.canSubjectTokenActAs(subject, actor, accessTokenType));
        }
    }

    @Test
    void verifyActorToken() {
        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedActorTokenTypes(Set.of(".*"))
            .setRequiredActorTokenAttributes(Map.of("common-name", List.of("nothing|.*cas")));
        val actor = CoreAuthenticationTestUtils.getAuthentication(
            CoreAuthenticationTestUtils.getPrincipal(UUID.randomUUID().toString(), Map.of("common-name", List.of("anything-cas"))));
        val subject = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal(UUID.randomUUID().toString()));
        assertTrue(policy.canSubjectTokenActAs(subject, actor, "anything"));
    }

    @Test
    void verifyActorAllowedForSubject() {
        val admin = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal("admin"));
        val other = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal("other"));
        val alice = CoreAuthenticationTestUtils.getAuthentication(
            CoreAuthenticationTestUtils.getPrincipal("alice", Map.of("delegates", List.of("admin", "helpdesk"))));
        val bob = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal("bob"));

        val unrestricted = new DefaultRegisteredServiceOAuthTokenExchangePolicy();
        assertTrue(unrestricted.canSubjectTokenActAs(bob, other, "anything"));

        val policy = new DefaultRegisteredServiceOAuthTokenExchangePolicy().setAllowedActorsAttribute("delegates");
        assertTrue(policy.canSubjectTokenActAs(alice, admin, "anything"));
        assertFalse(policy.canSubjectTokenActAs(alice, other, "anything"));
        assertFalse(policy.canSubjectTokenActAs(bob, admin, "anything"));

        val carol = CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal("carol"),
            new HashMap<>(Map.of("delegates", List.of("admin"))));
        assertFalse(policy.canSubjectTokenActAs(carol, admin, "anything"));
        assertFalse(policy.canSubjectTokenActAs(alice, CoreAuthenticationTestUtils.getAuthentication(
            CoreAuthenticationTestUtils.getPrincipal("ADMIN")), "anything"));
    }
}
