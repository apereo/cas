package org.springframework.web.servlet.theme;

import org.springframework.web.servlet.ThemeResolver;
import lombok.Getter;
import lombok.Setter;
import org.apereo.cas.util.RegexUtils;
import java.util.regex.Pattern;

/**
 * This is {@link AbstractThemeResolver}.
 *
 * @author Misagh Moayyed
 * @since 7.3.0
 */
public abstract class AbstractThemeResolver implements ThemeResolver {

    /**
     * Out-of-the-box value for the default theme name: "theme".
     */
    public static final String ORIGINAL_DEFAULT_THEME_NAME = "theme";

    private static final Pattern THEME_NAME = RegexUtils.createPattern("[a-zA-Z0-9_-]++(?:\\.[a-zA-Z0-9_-]++)*+");

    @Getter
    @Setter
    private String defaultThemeName = ORIGINAL_DEFAULT_THEME_NAME;

    /**
     * Whether the theme name is a plain identifier that may become part of a resource path or template name:
     * letters, digits, hyphens and underscores, with single dots between nonempty segments.
     * Theme names can come from request headers and cookies, so anything else is refused.
     *
     * @param themeName the theme name
     * @return true if the theme name is a plain identifier
     */
    public static boolean isValidThemeName(final String themeName) {
        return themeName != null && THEME_NAME.matcher(themeName).matches();
    }
}
