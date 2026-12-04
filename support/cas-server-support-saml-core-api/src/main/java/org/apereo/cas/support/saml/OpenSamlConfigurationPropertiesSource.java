package org.apereo.cas.support.saml;

import module java.base;
import lombok.val;
import org.opensaml.core.config.ConfigurationProperties;
import org.opensaml.core.config.ConfigurationPropertiesSource;
import org.opensaml.core.config.provider.PropertiesAdapter;

/**
 * This is {@link OpenSamlConfigurationPropertiesSource}.
 *
 * @author Misagh Moayyed
 * @since 7.0.0
 */
public class OpenSamlConfigurationPropertiesSource implements ConfigurationPropertiesSource {

    /**
     * Configuration property that controls strict mode parsing of XML payloads.
     * Strict mode typically rejects all unknown (unsupported by OpenSAML) XML tags and attributes.
     */
    public static final String CONFIG_STRICT_MODE = "opensaml.config.xml.unmarshall.strictMode";
    /**
     * Configuration property that controls whether line breaks particularly in certificates should be ignored.
     */
    public static final String CONFIG_SUN_XML_IGNORE_LINEBREAKS = "com.sun.org.apache.xml.internal.security.ignoreLineBreaks";
    /**
     * Configuration property that controls whether line breaks particularly in certificates should be ignored.
     */
    public static final String CONFIG_APACHE_XML_IGNORE_LINEBREAKS = "org.apache.xml.security.ignoreLineBreaks";

    /**
     * Configuration property of the Shibboleth libraries under OpenSAML that removes whitespace from Base64 data before it
     * is decoded. commons-codec 1.23 decodes Base64 strictly: it accepts only lines of exactly 76 characters ending with a
     * line feed, so certificates wrapped at 64 columns in metadata and line-wrapped SAML messages no longer decode
     * (<a href="https://shibboleth.atlassian.net/browse/JSSH-84">JSSH-84</a>). Shibboleth does not support commons-codec
     * 1.23 and offers this property, read once when its Base64 and Base32 support classes are loaded, as a workaround.
     * TODO: revisit with the next major release of the Shibboleth shared libraries, which is expected to replace its
     * Base64 support and should make this property unnecessary.
     */
    public static final String CONFIG_SHIBBOLETH_BASE64_SANITIZE_WHITESPACE = "net.shibboleth.shared.codec.base64.sanitizeWhitespace";

    static {
        configureSystemProperties();
    }

    /**
     * Set the system properties that OpenSAML and the libraries under it read once, as their classes are loaded. This runs
     * when this class is loaded; code that may decode Base64 before OpenSAML is initialized calls it first, so that the
     * Shibboleth Base64 support is loaded with {@link #CONFIG_SHIBBOLETH_BASE64_SANITIZE_WHITESPACE} in place. A value of
     * that property given to the JVM is kept.
     */
    public static void configureSystemProperties() {
        System.setProperty(CONFIG_STRICT_MODE, "true");
        System.setProperty(CONFIG_SUN_XML_IGNORE_LINEBREAKS, "true");
        System.setProperty(CONFIG_APACHE_XML_IGNORE_LINEBREAKS, "true");
        if (System.getProperty(CONFIG_SHIBBOLETH_BASE64_SANITIZE_WHITESPACE) == null) {
            System.setProperty(CONFIG_SHIBBOLETH_BASE64_SANITIZE_WHITESPACE, "true");
        }
    }
    
    @Override
    public ConfigurationProperties getProperties() {
        val properties = new Properties();
        properties.setProperty(CONFIG_APACHE_XML_IGNORE_LINEBREAKS, "true");
        properties.setProperty(CONFIG_SUN_XML_IGNORE_LINEBREAKS, "true");
        properties.setProperty(CONFIG_STRICT_MODE, "false");
        return new PropertiesAdapter(properties);
    }
}
