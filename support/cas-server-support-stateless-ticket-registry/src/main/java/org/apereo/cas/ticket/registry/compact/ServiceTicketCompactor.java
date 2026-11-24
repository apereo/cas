package org.apereo.cas.ticket.registry.compact;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.AuthenticationHandler;
import org.apereo.cas.authentication.AuthenticationManager;
import org.apereo.cas.authentication.CoreAuthenticationUtils;
import org.apereo.cas.authentication.Credential;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.authentication.DefaultAuthenticationHandlerExecutionResult;
import org.apereo.cas.authentication.RememberMeCredential;
import org.apereo.cas.authentication.principal.PrincipalFactory;
import org.apereo.cas.authentication.principal.Service;
import org.apereo.cas.authentication.principal.ServiceFactory;
import org.apereo.cas.ticket.AuthenticationAwareTicket;
import org.apereo.cas.ticket.RenewableServiceTicket;
import org.apereo.cas.ticket.ServiceAwareTicket;
import org.apereo.cas.ticket.ServiceTicket;
import org.apereo.cas.ticket.ServiceTicketFactory;
import org.apereo.cas.ticket.Ticket;
import org.apereo.cas.ticket.TicketFactory;
import org.apereo.cas.ticket.expiration.FixedInstantExpirationPolicy;
import org.apereo.cas.ticket.registry.TicketCompactor;
import org.apereo.cas.util.DateTimeUtils;
import com.google.common.base.Splitter;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;

/**
 * This is {@link ServiceTicketCompactor}.
 *
 * @author Misagh Moayyed
 * @since 7.0.0
 */
@RequiredArgsConstructor
public class ServiceTicketCompactor implements TicketCompactor<ServiceTicket> {
    private static final int TENANT_INDEX = 6;

    private final ObjectProvider<@NonNull TicketFactory> ticketFactory;
    private final ServiceFactory serviceFactory;
    private final PrincipalFactory principalFactory;
    @Getter
    private long maximumTicketLength = 256;

    @Override
    public String compact(final StringBuilder builder, final Ticket ticket) throws Exception {
        if (ticket instanceof final ServiceAwareTicket sat && Objects.nonNull(sat.getService())) {
            builder.append(DELIMITER).append(StringUtils.defaultString(sat.getService().getShortenedId()));
        } else {
            builder.append(DELIMITER).append('*');
        }
        if (ticket instanceof final RenewableServiceTicket rst) {
            builder.append(DELIMITER).append(BooleanUtils.toString(rst.isFromNewLogin(), "1", "0"));
        } else {
            builder.append(DELIMITER).append('0');
        }

        if (ticket instanceof final AuthenticationAwareTicket aat) {
            builder.append(compactAuthenticationAttempt(aat).toString());
        } else {
            builder.append(DELIMITER).append('*').append(DELIMITER).append('0');
        }
        compactTenant(builder, ticket);
        return builder.toString();
    }

    @Override
    public Class<ServiceTicket> getTicketType() {
        return ServiceTicket.class;
    }

    @Override
    public Ticket expand(final String ticketId) throws Throwable {
        val structure = parse(ticketId);

        val service = expandService(serviceFactory, structure, TENANT_INDEX);
        val credentialsProvided = BooleanUtils.toBoolean(structure.ticketElements().get(3));
        val authentication = expandAuthentication(principalFactory, structure);
        val serviceTicketFactory = (ServiceTicketFactory) ticketFactory.getObject().get(getTicketType());
        val serviceTicket = serviceTicketFactory.create(service, authentication, credentialsProvided, getTicketType());
        serviceTicket.setExpirationPolicy(new FixedInstantExpirationPolicy(structure.expirationTime()));
        serviceTicket.setCreationTime(DateTimeUtils.zonedDateTimeOf(structure.creationTime()));
        return serviceTicket;
    }

    /**
     * Append the tenant of the ticket as the last field, when the ticket has one.
     * Tickets compacted without it still expand, as tickets without a tenant.
     *
     * @param builder the builder
     * @param ticket  the ticket
     */
    static void compactTenant(final StringBuilder builder, final Ticket ticket) {
        if (StringUtils.isNotBlank(ticket.getTenantId())) {
            builder.append(DELIMITER).append(ticket.getTenantId());
        }
    }

    /**
     * Create the service of a compacted ticket, with the tenant recorded at the given position, if any.
     * Tickets created through the ticket factories take their tenant from this service.
     *
     * @param serviceFactory the service factory
     * @param structure      the compacted ticket
     * @param tenantIndex    the position of the tenant
     * @return the service
     */
    static Service expandService(final ServiceFactory serviceFactory, final CompactTicket structure, final int tenantIndex) {
        val service = serviceFactory.createService(structure.ticketElements().get(CompactTicketIndexes.SERVICE.getIndex()));
        if (service != null && structure.ticketElements().size() > tenantIndex
            && StringUtils.isNotBlank(structure.ticketElements().get(tenantIndex))) {
            service.setTenant(structure.ticketElements().get(tenantIndex));
        }
        return service;
    }

    protected StringBuilder compactAuthenticationAttempt(final AuthenticationAwareTicket authenticationAwareTicket) {
        val authentication = authenticationAwareTicket.getAuthentication();
        val builder = new StringBuilder();
        if (authentication != null) {
            val handlers = String.join("#", authentication.getSuccesses().keySet());
            val principalId = authentication.getPrincipal().getId();
            val credentialTypes = authentication.getCredentials().stream()
                .map(credential -> credential.getClass().getSimpleName()).collect(Collectors.joining("#"));
            builder.append(DELIMITER).append(principalId).append(':').append(handlers).append(':').append(credentialTypes);

            val rememberMe = BooleanUtils.toString(CoreAuthenticationUtils.isRememberMeAuthentication(authentication), "1", "0");
            builder.append(DELIMITER).append(rememberMe);
        }
        return builder;
    }

    protected Authentication expandAuthentication(final PrincipalFactory principalFactory, final CompactTicket structure) throws Throwable {
        val authenticationData = Splitter.on(":").splitToList(structure.ticketElements().get(4));
        val principal = principalFactory.createPrincipal(authenticationData.getFirst());
        val handlers = Arrays.stream(authenticationData.get(1).split("#")).collect(Collectors.toSet());
        val credentialTypes = Arrays.stream(authenticationData.get(2).split("#")).collect(Collectors.toSet());
        val rememberMe = BooleanUtils.toBoolean(structure.ticketElements().get(5));

        return DefaultAuthenticationBuilder
            .newInstance()
            .setPrincipal(principal)
            .addAttribute(RememberMeCredential.AUTHENTICATION_ATTRIBUTE_REMEMBER_ME, rememberMe)
            .addAttribute(Credential.CREDENTIAL_TYPE_ATTRIBUTE, credentialTypes)
            .addAttribute(AuthenticationHandler.SUCCESSFUL_AUTHENTICATION_HANDLERS, handlers)
            .setSuccesses(handlers.stream().collect(Collectors.toMap(Function.identity(),
                name -> new DefaultAuthenticationHandlerExecutionResult(name, principal))))
            .addAttribute(AuthenticationManager.AUTHENTICATION_METHOD_ATTRIBUTE, handlers)
            .build();
    }
}
