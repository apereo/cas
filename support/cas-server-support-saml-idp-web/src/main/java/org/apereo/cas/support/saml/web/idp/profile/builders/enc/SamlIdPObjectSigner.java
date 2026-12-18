package org.apereo.cas.support.saml.web.idp.profile.builders.enc;

import module java.base;
import org.apereo.cas.support.saml.services.SamlRegisteredService;
import org.apereo.cas.support.saml.services.idp.metadata.SamlRegisteredServiceMetadataAdaptor;
import org.opensaml.messaging.context.MessageContext;
import org.opensaml.saml.common.SAMLObject;
import org.opensaml.saml.metadata.resolver.MetadataResolver;
import org.opensaml.saml.saml2.core.RequestAbstractType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link SamlIdPObjectSigner}.
 *
 * @author Misagh Moayyed
 * @since 6.4.0
 */
public interface SamlIdPObjectSigner {
    /**
     * Default bean name.
     */
    String DEFAULT_BEAN_NAME = "samlObjectSigner";

    /**
     * Sign a saml object by invoking the outbound security handlers on an outbound context built for it.
     * The given message context is the one of the request being answered; it is read, for the authenticated-peer
     * flag that decides whether an endpoint named by the request can be trusted, and left unchanged.
     *
     * @param <T>            the type parameter
     * @param samlObject     the saml object
     * @param service        the service
     * @param adaptor        the adaptor
     * @param response       the response
     * @param request        the request
     * @param binding        the binding
     * @param authnRequest   the request being answered
     * @param messageContext the message context of the request being answered
     * @return the saml object
     * @throws Exception the saml exception
     */
    <T extends SAMLObject> T encode(T samlObject,
                                    SamlRegisteredService service,
                                    SamlRegisteredServiceMetadataAdaptor adaptor,
                                    HttpServletResponse response,
                                    HttpServletRequest request,
                                    String binding,
                                    RequestAbstractType authnRequest,
                                    MessageContext messageContext)
            throws Exception;

    /**
     * Gets saml idp metadata resolver.
     *
     * @return the saml id p metadata resolver
     */
    MetadataResolver getSamlIdPMetadataResolver();
}
