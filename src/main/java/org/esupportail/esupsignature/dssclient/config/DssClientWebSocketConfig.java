package org.esupportail.esupsignature.dssclient.config;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dssclient.ws.DssClientWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URI;
import java.util.Map;

@Configuration
@EnableWebSocket
public class DssClientWebSocketConfig implements WebSocketConfigurer {

    private final DssClientWebSocketHandler dssClientWebSocketHandler;
    private final GlobalProperties globalProperties;

    public DssClientWebSocketConfig(DssClientWebSocketHandler dssClientWebSocketHandler, GlobalProperties globalProperties) {
        this.dssClientWebSocketHandler = dssClientWebSocketHandler;
        this.globalProperties = globalProperties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(dssClientWebSocketHandler, "/dss-client/ws")
                .addInterceptors(originHandshakeInterceptor())
                .setAllowedOriginPatterns(buildAllowedOriginPattern());
    }

    private String buildAllowedOriginPattern() {
        String rootUrl = globalProperties.getRootUrl();
        if (!StringUtils.hasText(rootUrl)) {
            return "*";
        }
        try {
            URI uri = URI.create(rootUrl);
            String host = uri.getHost();
            if (!StringUtils.hasText(host)) {
                return "*";
            }
            StringBuilder origin = new StringBuilder(uri.getScheme()).append("://").append(host);
            if (uri.getPort() > 0) {
                origin.append(":").append(uri.getPort());
            }
            return origin.toString();
        } catch (IllegalArgumentException e) {
            return "*";
        }
    }

    private HandshakeInterceptor originHandshakeInterceptor() {
        return new HandshakeInterceptor() {
            @Override
            public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler, Map<String, Object> attributes) {
                String origin = request.getHeaders().getFirst(HttpHeaders.ORIGIN);
                if (!StringUtils.hasText(origin)) {
                    return true;
                }
                if (origin.equals(buildAllowedOriginPattern())) {
                    return true;
                }
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }

            @Override
            public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler wsHandler, Exception exception) {
            }
        };
    }
}
