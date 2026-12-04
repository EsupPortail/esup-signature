package org.esupportail.esupsignature.config;

public class SignTextpartPrefillProperties {
    public enum Source {
        none, ldap, oidc
    }

    private Source source = Source.none;
    private String attribute;
    private boolean profileFallbackEnabled;
    private String labelKey;
    private String profileLabelKey;

    public Source getSource() {
        return source;
    }
    public void setSource(Source source) {
        this.source = source;
    }

    public String getAttribute() {
        return attribute;
    }
    public void setAttribute(String attribute) {
        this.attribute = attribute;
    }

    public boolean isProfileFallbackEnabled() {
        return profileFallbackEnabled;
    }
    public void setProfileFallbackEnabled(boolean profileFallbackEnabled) {
        this.profileFallbackEnabled = profileFallbackEnabled;
    }

    public String getLabelKey() {
        return labelKey;
    }
    public void setLabelKey(String labelKey) {
        this.labelKey = labelKey;
    }
    public String getProfileLabelKey() {
        return profileLabelKey;
    }

    public void setProfileLabelKey(String profileLabelKey) {
        this.profileLabelKey = profileLabelKey;
    }
}
