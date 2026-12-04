package org.esupportail.esupsignature.dto.ws;

import jakarta.validation.constraints.NotNull;

public class RecipientWsDto {

    private Long id;
    private Integer step = 1;
    @NotNull
    private String email;
    private String phone = "";
    private String hidedPhone = "";
    private String name = "";
    private String firstName = "";
    private Boolean forceSms = false;

    private String allowedExternalAuths;

    public String getAllowedExternalAuths() {
        return allowedExternalAuths;
    }

    public void setAllowedExternalAuths(String allowedExternalAuths) {
        this.allowedExternalAuths = allowedExternalAuths;
    }

    public RecipientWsDto() {
    }

    public RecipientWsDto(String email) {
        this.email = email;
    }

    public RecipientWsDto(Long id, String email) {
        this.id = id;
        this.email = email;
    }

    public RecipientWsDto(Long id, String email, String phone) {
        this.id = id;
        this.email = email;
        this.phone = phone;
        this.hidedPhone = getHidedPhone();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getStep() {
        return step;
    }

    public void setStep(Integer step) {
        this.step = step;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        if (!"creator".equals(email) && !email.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")) {
            throw new IllegalArgumentException("invalide email : " + email);
        }
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public String getHidedPhone() {
        if (phone == null || phone.length() <= 4) {
            return phone; // trop court pour masquer
        }
        int starsCount = phone.length() - 4;
        String stars = "*".repeat(starsCount);
        String last4 = phone.substring(phone.length() - 4);
        return stars + last4;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public Boolean getForceSms() {
        return forceSms;
    }

    public void setForceSms(Boolean forceSms) {
        this.forceSms = forceSms;
    }

}
