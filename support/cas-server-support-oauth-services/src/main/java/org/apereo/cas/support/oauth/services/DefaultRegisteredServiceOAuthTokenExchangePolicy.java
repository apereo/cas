package org.apereo.cas.support.oauth.services;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.configuration.support.DurationCapable;
import org.apereo.cas.configuration.support.RegularExpressionCapable;
import org.apereo.cas.services.RegisteredService;
import org.apereo.cas.util.RegexUtils;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

/**
 * This is {@link DefaultRegisteredServiceOAuthTokenExchangePolicy}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Getter
@Setter
@EqualsAndHashCode
@AllArgsConstructor
@NoArgsConstructor
@JsonTypeInfo(use = JsonTypeInfo.Id.CLASS)
@ToString
@JsonInclude(JsonInclude.Include.NON_DEFAULT)
@Accessors(chain = true)
@Slf4j
public class DefaultRegisteredServiceOAuthTokenExchangePolicy implements RegisteredServiceOAuthTokenExchangePolicy {
    @Serial
    private static final long serialVersionUID = 1415436756392637729L;

    @RegularExpressionCapable
    private Set<String> allowedResources;

    @RegularExpressionCapable
    private Set<String> allowedAudience;

    @RegularExpressionCapable
    private Set<String> allowedTokenTypes;

    @RegularExpressionCapable
    private Set<String> allowedActorTokenTypes;

    @RegularExpressionCapable
    private Map<String, List<String>> requiredActorTokenAttributes;

    @RegularExpressionCapable
    private Set<String> allowedSubjectClientIds;

    @RegularExpressionCapable
    private Set<String> allowedActorClientIds;

    private boolean requireActorToken;

    private boolean allowRefreshTokenSubject;

    private @Nullable String allowedActorsAttribute;

    @DurationCapable
    private @Nullable String maxTimeToLive;

    @Override
    public boolean isTokenExchangeAllowed(final RegisteredService registeredService, final Set<String> resources,
                                          final Set<String> audience, final String requestedType) {
        val tokenTypeAllowed = allowedTokenTypes == null || allowedTokenTypes.stream().anyMatch(type -> matches(type, requestedType));
        val allowedExchange = isTargetAllowed(resources, audience) && tokenTypeAllowed;
        if (!allowedExchange) {
            LOGGER.warn("Token exchange is not allowed for service [{}] for resource [{}], audience [{}] or requested token type[{}]",
                registeredService.getName(), resources, audience, requestedType);
        }
        return allowedExchange;
    }

    @Override
    public boolean isTargetAllowed(final Set<String> resources, final Set<String> audience) {
        val resourceAllowed = allowedResources == null
            || (!resources.isEmpty() && RegisteredServiceOAuthResourceMatcher.areResourcesAllowed(allowedResources, resources));
        val audienceAllowed = allowedAudience == null || (!audience.isEmpty()
            && audience.stream().allMatch(aud -> allowedAudience.stream().anyMatch(pattern -> matches(pattern, aud))));
        return resourceAllowed && audienceAllowed;
    }

    @Override
    public boolean isActorTokenTypeAllowed(final String actorTokenType) {
        return allowedActorTokenTypes == null || allowedActorTokenTypes.stream().anyMatch(type -> matches(type, actorTokenType));
    }

    @Override
    public boolean canSubjectTokenActAs(final Authentication subject, final Authentication actor, final String actorTokenType) {
        val actorTokenTypeAllowed = isActorTokenTypeAllowed(actorTokenType);

        val availableAttributes = new HashMap<>(actor.getAttributes());
        availableAttributes.putAll(actor.getPrincipal().getAttributes());

        val actorTokenAllowed = requiredActorTokenAttributes == null || requiredActorTokenAttributes
            .entrySet()
            .stream()
            .allMatch(entry -> {
                val requiredAttributeValues = entry.getValue();
                val actorAttributeValues = availableAttributes.get(entry.getKey());
                return actorAttributeValues != null && requiredAttributeValues.stream()
                    .allMatch(pattern -> actorAttributeValues.stream().anyMatch(value -> matches(pattern, Objects.toString(value, null))));
            });
        return actorTokenTypeAllowed && actorTokenAllowed && isActorAllowedForSubject(subject, actor);
    }

    /**
     * Whether the actor may act for the user the subject token names. When {@link #allowedActorsAttribute} is defined,
     * that principal attribute of the subject, as the subject token carries it, lists who may act for that user, and the
     * subject of the actor token must equal one of its values; a subject without the attribute has no one acting for it.
     * Authentication attributes are not consulted: some of them come from the request, such as the claims a client asks
     * for, so a client could otherwise name its own actors. Without the attribute name, any actor the rest of the policy
     * accepts may act for any user.
     *
     * @param subject the authentication of the subject token
     * @param actor   the authentication of the actor token
     * @return true/false
     */
    private boolean isActorAllowedForSubject(final Authentication subject, final Authentication actor) {
        if (StringUtils.isBlank(allowedActorsAttribute)) {
            return true;
        }
        val allowedActors = Objects.requireNonNullElseGet(subject.getPrincipal().getAttributes().get(allowedActorsAttribute), List::of);
        val actorId = actor.getPrincipal().getId();
        val allowed = allowedActors.stream().anyMatch(value -> Objects.equals(Objects.toString(value, null), actorId));
        if (!allowed) {
            LOGGER.warn("Actor [{}] is not listed by attribute [{}] of subject [{}] as allowed to act for it",
                actorId, allowedActorsAttribute, subject.getPrincipal().getId());
        }
        return allowed;
    }

    /**
     * Whether the client may exchange tokens issued to another client: the client id must match one of
     * {@link #allowedSubjectClientIds} in full, case-sensitively.
     *
     * @param subjectClientId the client the subject token was issued to
     * @return true/false
     */
    @Override
    public boolean isSubjectClientAllowed(final String subjectClientId) {
        return allowedSubjectClientIds != null
            && RegisteredServiceOAuthResourceMatcher.isResourceAllowed(allowedSubjectClientIds, subjectClientId);
    }

    /**
     * Whether the client may present actor tokens issued to another client: the client id must match one of
     * {@link #allowedActorClientIds} in full, case-sensitively.
     *
     * @param actorClientId the client the actor token was issued to
     * @return true/false
     */
    @Override
    public boolean isActorClientAllowed(final String actorClientId) {
        return allowedActorClientIds != null
            && RegisteredServiceOAuthResourceMatcher.isResourceAllowed(allowedActorClientIds, actorClientId);
    }

    /**
     * Whether the value matches the pattern in full, ignoring case. A pattern that matched any part of the value would let
     * {@code https://api\\.example\\.org} allow {@code https://api.example.org.evil.com}.
     *
     * @param pattern the pattern
     * @param value   the value
     * @return true/false
     */
    private static boolean matches(final String pattern, @Nullable final String value) {
        return StringUtils.isNotBlank(value) && RegexUtils.matches(RegexUtils.createPattern(pattern), value);
    }

    @Override
    public boolean definesAllowedAudience() {
        return allowedAudience != null;
    }

    @Override
    public boolean requiresActorToken() {
        return requireActorToken;
    }

    @Override
    public boolean allowsRefreshTokenSubject() {
        return allowRefreshTokenSubject;
    }
}
