package org.apereo.cas.ticket.accesstoken;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.authentication.principal.PrincipalFactory;
import org.apereo.cas.authentication.principal.ServiceFactory;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.ticket.Ticket;
import org.apereo.cas.ticket.TicketFactory;
import org.apereo.cas.ticket.expiration.FixedInstantExpirationPolicy;
import org.apereo.cas.ticket.registry.compact.CompactTicketAuthentication;
import org.apereo.cas.ticket.registry.compact.CompactTicketCodec;
import org.apereo.cas.ticket.registry.compact.TicketCompactor;
import org.apereo.cas.util.DateTimeUtils;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;

/**
 * This is {@link OAuth20AccessTokenCompactor}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@RequiredArgsConstructor
public class OAuth20AccessTokenCompactor implements TicketCompactor<OAuth20AccessToken> {
    private static final int CLIENT_ID_INDEX = 3;

    private static final int SCOPES_INDEX = 4;

    private static final int RESPONSE_TYPE_INDEX = 5;

    private static final int GRANT_TYPE_INDEX = 6;

    private static final int CREDENTIAL_CONFIGURATION_IDS_INDEX = 7;

    private static final int AUTHORIZATION_DETAILS_INDEX = 8;

    private static final int RESOURCES_INDEX = 9;

    private static final int AUDIENCE_INDEX = 10;

    private static final int AUTHENTICATION_INDEX = 11;

    private static final int ACTOR_INDEX = AUTHENTICATION_INDEX + CompactTicketAuthentication.FIELD_COUNT;

    private final ObjectProvider<TicketFactory> ticketFactory;

    private final ServiceFactory serviceFactory;

    private final PrincipalFactory principalFactory;

    private final Collection<String> retainedAuthenticationAttributes;

    @Getter
    private long maximumTicketLength = MAXIMUM_TICKET_LENGTH;

    @Override
    public void compactFields(final List<String> fields, final Ticket ticket) throws Exception {
        val accessToken = (OAuth20AccessToken) ticket;
        fields.add(StringUtils.defaultString(accessToken.getService().getShortenedId()));
        fields.add(StringUtils.defaultString(accessToken.getClientId()));
        fields.add(CompactTicketCodec.encodeValues(accessToken.getScopes()));
        fields.add(Objects.requireNonNullElse(accessToken.getResponseType(), OAuth20ResponseTypes.CODE).name());
        fields.add(Objects.requireNonNullElse(accessToken.getGrantType(), OAuth20GrantTypes.AUTHORIZATION_CODE).name());
        fields.add(CompactTicketCodec.encodeValues(Objects.requireNonNullElseGet(accessToken.getCredentialConfigurationIds(), List::of)));
        fields.add(OAuth20Utils.toCompactAuthorizationDetails(accessToken.getAuthorizationDetails()));
        fields.add(CompactTicketCodec.encodeValues(accessToken.getResources()));
        fields.add(CompactTicketCodec.encodeValues(accessToken.getAudience()));
        CompactTicketAuthentication.compact(fields, accessToken.getAuthentication(), retainedAuthenticationAttributes);
        val actor = OAuth20Utils.toCompactActor(accessToken.getAuthentication());
        if (StringUtils.isNotBlank(actor)) {
            fields.add(actor);
        }
    }

    @Override
    public Class<OAuth20AccessToken> getTicketType() {
        return OAuth20AccessToken.class;
    }

    @Override
    public Ticket expand(final String compactTicket) throws Throwable {
        val structure = parse(compactTicket, ACTOR_INDEX, 1);
        val service = Objects.requireNonNull(serviceFactory.createService(structure.get(CompactTicketIndexes.SERVICE)));
        val authentication = expandAuthentication(structure.ticketElements());
        val responseType = OAuth20ResponseTypes.valueOf(structure.get(RESPONSE_TYPE_INDEX));
        val grantType = OAuth20GrantTypes.valueOf(structure.get(GRANT_TYPE_INDEX));
        val factory = (OAuth20AccessTokenFactory) ticketFactory.getObject().get(getTicketType());
        val accessToken = factory.create(service, authentication, null,
            CompactTicketCodec.decodeValues(structure.get(SCOPES_INDEX)),
            CompactTicketCodec.decodeValues(structure.get(RESOURCES_INDEX)), null, structure.get(CLIENT_ID_INDEX),
            new HashMap<>(), responseType, grantType);
        val credentialConfigurationIds = CompactTicketCodec.decodeValues(structure.get(CREDENTIAL_CONFIGURATION_IDS_INDEX));
        if (!credentialConfigurationIds.isEmpty()) {
            accessToken.setCredentialConfigurationIds(credentialConfigurationIds);
        }
        accessToken.setAuthorizationDetails(OAuth20Utils.fromCompactAuthorizationDetails(structure.get(AUTHORIZATION_DETAILS_INDEX)));
        accessToken.setAudience(CompactTicketCodec.decodeValues(structure.get(AUDIENCE_INDEX)));
        accessToken.setCreationTime(DateTimeUtils.zonedDateTimeOf(structure.creationTime()));
        accessToken.setExpirationPolicy(new FixedInstantExpirationPolicy(structure.expirationTime()));
        return accessToken;
    }

    /**
     * Expand the authentication of the access token, with the actor a token exchange issued it for (RFC 8693, section
     * 4.1), which the compact form carries in a field of its own after the authentication, and only when there is one.
     * Without it, a delegated token would expand as a plain token for its subject.
     *
     * @param ticketElements the fields of the compact ticket
     * @return the authentication
     * @throws Throwable the throwable
     */
    protected Authentication expandAuthentication(final List<String> ticketElements) throws Throwable {
        val authentication = CompactTicketAuthentication.expand(principalFactory, ticketElements, AUTHENTICATION_INDEX);
        val actor = ticketElements.size() > ACTOR_INDEX ? OAuth20Utils.fromCompactActor(ticketElements.get(ACTOR_INDEX)) : null;
        return actor == null
            ? authentication
            : DefaultAuthenticationBuilder.newInstance(authentication).addAttribute(OAuth20Constants.CLAIM_ACT, actor).build();
    }
}
