package org.esupportail.esupsignature.config.tomcat;

import jakarta.servlet.ServletException;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.core.env.Environment;
import org.springframework.security.web.util.matcher.IpAddressMatcher;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class ProxyAccessValve extends ValveBase {
    private static final Logger logger = LoggerFactory.getLogger(ProxyAccessValve.class);
    private static final String LOCAL_PROXIES = "127\\.0\\.0\\.1|::1|0:0:0:0:0:0:0:1";
    private static final long LOG_INTERVAL = Duration.ofMinutes(1).toNanos();
    private final IpAddressMatcher ipv4Loopback = new IpAddressMatcher("127.0.0.0/8");
    private final IpAddressMatcher ipv6Loopback = new IpAddressMatcher("::1");
    private final boolean allowDirectConnections;
    private final String internalProxies;
    private final String trustedProxies;
    private final Pattern internalPattern;
    private final Pattern trustedPattern;
    private final MessageSource messageSource;
    private final LongSupplier nanoTime;
    private boolean refusalLogged;
    private long lastLogTime;
    private long suppressed;

    public ProxyAccessValve(WebSecurityProperties webSecurityProperties, Environment environment, MessageSource messageSource) {
        this(webSecurityProperties, environment, messageSource, System::nanoTime);
    }

    ProxyAccessValve(WebSecurityProperties webSecurityProperties, Environment environment, MessageSource messageSource, LongSupplier nanoTime) {
        super(true);
        this.messageSource = messageSource;
        this.nanoTime = nanoTime;
        this.allowDirectConnections = webSecurityProperties.isAllowDirectConnections();
        String strategy = environment.getProperty("server.forward-headers-strategy", "native");
        if (!"native".equalsIgnoreCase(strategy)) {
            throw new IllegalArgumentException(message("tomcat.access.forwardingStrategy"));
        }
        this.internalProxies = environment.getProperty("server.tomcat.remoteip.internal-proxies", "");
        this.trustedProxies = environment.getProperty("server.tomcat.remoteip.trusted-proxies", LOCAL_PROXIES);
        this.internalPattern = compile(internalProxies);
        this.trustedPattern = compile(trustedProxies);
    }

    private Pattern compile(String expression) {
        try {
            Pattern pattern = Pattern.compile(expression);
            if (pattern.matcher("").matches() && !expression.isEmpty()) {
                throw new IllegalArgumentException(message("tomcat.access.invalidPattern"));
            }
            return pattern;
        } catch (PatternSyntaxException exception) {
            throw new IllegalArgumentException(message("tomcat.access.invalidPattern"), exception);
        }
    }

    String getInternalProxies() {
        return internalProxies;
    }

    String getTrustedProxies() {
        return trustedProxies;
    }

    void logConfiguration() {
        if (allowDirectConnections) {
            logger.warn(message("tomcat.access.directEnabled"));
        } else {
            logger.info(message("tomcat.access.enabled"));
        }
    }

    @Override
    public void invoke(Request request, Response response) throws IOException, ServletException {
        String peerAddress = request.getPeerAddr();
        if (peerAddress != null && (ipv4Loopback.matches(peerAddress) || ipv6Loopback.matches(peerAddress)
                || internalPattern.matcher(peerAddress).matches() || trustedPattern.matcher(peerAddress).matches())
                || allowDirectConnections) {
            getNext().invoke(request, response);
        } else {
            logRefusal(peerAddress);
            response.sendError(403);
        }
    }

    private synchronized void logRefusal(String peerAddress) {
        long now = nanoTime.getAsLong();
        if (!refusalLogged || now - lastLogTime >= LOG_INTERVAL) {
            logger.error(message("tomcat.access.refused", peerAddress, suppressed));
            refusalLogged = true;
            lastLogTime = now;
            suppressed = 0;
        } else {
            suppressed++;
        }
    }

    private String message(String key, Object... arguments) {
        Locale locale = Locale.ENGLISH;
        if (Locale.FRENCH.getLanguage().equals(Locale.getDefault().getLanguage())) {
            locale = Locale.FRENCH;
        }
        return messageSource.getMessage(key, arguments, locale);
    }
}
