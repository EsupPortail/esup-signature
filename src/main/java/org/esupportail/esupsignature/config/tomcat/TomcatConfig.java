package org.esupportail.esupsignature.config.tomcat;

import org.apache.catalina.connector.Connector;
import org.apache.catalina.webresources.ExtractingRoot;
import org.apache.coyote.ajp.AbstractAjpProtocol;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.catalina.Valve;
import org.apache.catalina.valves.RemoteIpValve;
import org.esupportail.esupsignature.config.security.WebSecurityProperties;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.servlet.ServletContextInitializer;
import org.springframework.context.MessageSource;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Configuration
public class TomcatConfig {

    private static final Logger logger = LoggerFactory.getLogger(TomcatConfig.class);

    private final TomcatAjpProperties tomcatAjpProperties;
    private final GlobalProperties globalProperties;
    private final Environment environment;
    private final WebSecurityProperties webSecurityProperties;
    private final MessageSource messageSource;

    public TomcatConfig(TomcatAjpProperties tomcatAjpProperties, GlobalProperties globalProperties, Environment environment, WebSecurityProperties webSecurityProperties, MessageSource messageSource) {
        this.tomcatAjpProperties = tomcatAjpProperties;
        this.globalProperties = globalProperties;
        this.environment = environment;
        this.webSecurityProperties = webSecurityProperties;
        this.messageSource = messageSource;
    }

    @Bean
    public TomcatServletWebServerFactory servletContainer() throws URISyntaxException, UnknownHostException {
        ProxyAccessValve proxyAccessValve = new ProxyAccessValve(webSecurityProperties, environment, messageSource);
        TomcatServletWebServerFactory tomcat = new TomcatServletWebServerFactory() {
            @Override
            public WebServer getWebServer(ServletContextInitializer... initializers) {
                configureProxyAccess(getEngineValves(), proxyAccessValve);
                return super.getWebServer(initializers);
            }
        };
        tomcat.addEngineValves(new MdcRequestValve());
        if (tomcatAjpProperties.getPort() == null) {
            return tomcat;
        }
        Connector ajpConnector = new Connector("AJP/1.3");
        ajpConnector.setPort(tomcatAjpProperties.getPort());
        ajpConnector.setProperty("address", tomcatAjpProperties.getAddress());
        ajpConnector.setAllowTrace(false);
        ajpConnector.setScheme(new URI(globalProperties.getRootUrl()).getScheme());
        if("https".equals(ajpConnector.getScheme())) {
            ajpConnector.setSecure(true);
        }
        ajpConnector.setAsyncTimeout(1200000);
        ajpConnector.setURIEncoding("UTF-8");
        ((AbstractAjpProtocol<?>) ajpConnector.getProtocolHandler()).setAddress(InetAddress.getByName(tomcatAjpProperties.getAddress()));
        ((AbstractAjpProtocol<?>) ajpConnector.getProtocolHandler()).setSecretRequired(false);
        ((AbstractAjpProtocol<?>) ajpConnector.getProtocolHandler()).setTomcatAuthentication(false);
        ((AbstractAjpProtocol<?>) ajpConnector.getProtocolHandler()).setMaxHeaderCount(400);
        tomcat.addAdditionalConnectors(ajpConnector);
        return tomcat;
    }

    static void configureProxyAccess(Collection<Valve> engineValves, ProxyAccessValve proxyAccessValve) {
        List<Valve> valves = new ArrayList<>(engineValves);
        engineValves.clear();
        engineValves.add(proxyAccessValve);
        boolean remoteIpConfigured = false;
        for (Valve valve : valves) {
            if (valve instanceof RemoteIpValve remoteIpValve) {
                remoteIpConfigured = true;
                remoteIpValve.setInternalProxies(proxyAccessValve.getInternalProxies());
                remoteIpValve.setTrustedProxies(proxyAccessValve.getTrustedProxies());
            }
            if (valve != proxyAccessValve) {
                engineValves.add(valve);
            }
        }
        if (!remoteIpConfigured) {
            RemoteIpValve remoteIpValve = new RemoteIpValve();
            remoteIpValve.setInternalProxies(proxyAccessValve.getInternalProxies());
            remoteIpValve.setTrustedProxies(proxyAccessValve.getTrustedProxies());
            engineValves.add(remoteIpValve);
        }
        proxyAccessValve.logConfiguration();
    }

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> servletContainerCustomizer() {
        final boolean reloadable = List.of(environment.getActiveProfiles()).contains("dev");
        logger.info("SetReloadable to " + reloadable);
        return new WebServerFactoryCustomizer<TomcatServletWebServerFactory>() {
            @Override
            public void customize(TomcatServletWebServerFactory container) {
                container.addContextCustomizers(
                        cntxt -> {
                            cntxt.setReloadable(reloadable);
                            cntxt.setResources(new ExtractingRoot());
                        }
                );
            }
        };
    }

}