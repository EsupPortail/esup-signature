package org.esupportail.esupsignature.dto.ui.global;

public class SignTextpartPrefillDto {
    private String value;
    private String id;
    private String label;
    private boolean available;
    private boolean editable;
    private boolean profileFallbackEnabled;

    public String getValue() {
        return value;
    }
    public void setValue(String value) {
        this.value = value;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public boolean isAvailable() {
        return available;
    }
    public void setAvailable(boolean available) {
        this.available = available;
    }

    public boolean isEditable() {
        return editable;
    }
    public void setEditable(boolean editable) {
        this.editable = editable;
    }
    public boolean isProfileFallbackEnabled() {
        return profileFallbackEnabled;
    }

    public void setProfileFallbackEnabled(boolean profileFallbackEnabled) {
        this.profileFallbackEnabled = profileFallbackEnabled;
    }
}
