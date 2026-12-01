package org.apereo.cas.support.oauth.services;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.services.RegisteredService;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * This is {@link RegisteredServiceOAuthTokenExchangePolicy}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.CLASS)
public interface RegisteredServiceOAuthTokenExchangePolicy extends Serializable {

    /**
     * Determines whether token exchange is allowed.
     *
     * @param registeredService the registered service
     * @param resources         the resources
     * @param audience          the audience
     * @param requestedType     the requested token type
     * @return true /false
     */
    boolean isTokenExchangeAllowed(RegisteredService registeredService, Set<String> resources,
                                   Set<String> audience, String requestedType);

    /**
     * Can subject token act.
     *
     * @param subject        the subject
     * @param actor          the actor
     * @param actorTokenType the actor token type
     * @return true/false
     */
    boolean canSubjectTokenActAs(Authentication subject, Authentication actor, String actorTokenType);

    /**
     * Whether the policy allows a token for the requested resources and audience. A refused target is reported as
     * {@code invalid_target}, any other refusal of the policy as {@code invalid_request} (RFC 8693, section 2.2.2).
     *
     * @param resources the requested resources
     * @param audience  the requested audience
     * @return true/false
     */
    default boolean isTargetAllowed(final Set<String> resources, final Set<String> audience) {
        return true;
    }

    /**
     * Whether the policy accepts actor tokens of the type, including the device secret of native SSO, which proves the
     * subject token rather than naming an actor.
     *
     * @param actorTokenType the actor token type
     * @return true/false
     */
    default boolean isActorTokenTypeAllowed(final String actorTokenType) {
        return true;
    }

    /**
     * Whether the client may exchange tokens issued to another client. A client always exchanges its own tokens;
     * tokens of other clients only when the policy lists them.
     *
     * @param subjectClientId the client the subject token was issued to
     * @return true/false
     */
    default boolean isSubjectClientAllowed(final String subjectClientId) {
        return false;
    }

    /**
     * Whether the client may present an actor token issued to another client. A client always acts with its own
     * tokens; with tokens of other clients only when the policy lists them.
     *
     * @param actorClientId the client the actor token was issued to
     * @return true/false
     */
    default boolean isActorClientAllowed(final String actorClientId) {
        return false;
    }

    /**
     * Whether the policy defines the audiences a token may be exchanged for. Without them, only registered
     * applications are accepted as an audience.
     *
     * @return true/false
     */
    default boolean definesAllowedAudience() {
        return false;
    }
}
