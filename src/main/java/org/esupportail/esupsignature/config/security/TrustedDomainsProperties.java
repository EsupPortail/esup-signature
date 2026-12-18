package org.esupportail.esupsignature.config.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "security.trusted-domains")
public class TrustedDomainsProperties {

    private List<String> additional = new ArrayList<>();

    private String cacheFile;

    private String domainsWhiteListUrl;

    public String getDomainsWhiteListUrl() {
        return domainsWhiteListUrl;
    }

    public void setDomainsWhiteListUrl(String domainsWhiteListUrl) {
        this.domainsWhiteListUrl = domainsWhiteListUrl;
    }

    public List<String> getAdditional() {
        return additional;
    }

    public void setAdditional(List<String> additional) {
        this.additional = additional;
    }

    public String getCacheFile() {
        return cacheFile;
    }

    public void setCacheFile(String cacheFile) {
        this.cacheFile = cacheFile;
    }
}
