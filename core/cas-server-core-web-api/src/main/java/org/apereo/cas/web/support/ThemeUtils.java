package org.apereo.cas.web.support;

import org.apereo.cas.util.RegexUtils;
import lombok.experimental.UtilityClass;
import java.util.regex.Pattern;

/**
 * Shared validation for theme resolvers and views.
 *
 * @author Misagh Moayyed
 * @since 7.3.10
 */
@UtilityClass
public class ThemeUtils {
    private static final Pattern THEME_NAME = RegexUtils.createPattern("[a-zA-Z0-9_-]++(?:\\.[a-zA-Z0-9_-]++)*+");

    /**
     * Check whether a theme name can be used in a resource path or template name.
     * Each dot-separated segment must contain one or more ASCII letters, digits, hyphens or underscores.
     *
     * @param themeName the theme name
     * @return true if the theme name is a plain identifier
     */
    public static boolean isValidThemeName(final String themeName) {
        return themeName != null && THEME_NAME.matcher(themeName).matches();
    }
}
