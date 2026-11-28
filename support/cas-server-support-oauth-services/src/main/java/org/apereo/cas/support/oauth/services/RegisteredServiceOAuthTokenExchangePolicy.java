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
     * Whether the policy defines the audiences a token may be exchanged for. Without them, only registered
     * applications are accepted as an audience.
     *
     * @return true/false
     */
    default boolean definesAllowedAudience() {
        return false;
    }
}
