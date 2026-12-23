package org.esupportail.esupsignature.dto.ui.global;

import org.esupportail.esupsignature.service.utils.sign.CertificateSubjectUtils;
import org.esupportail.esupsignature.entity.enums.SignLevel;

import java.util.Date;
import java.util.Set;

public class CertificatViewDto {

    private final Long id;
    private final String fileName;
    private final String title;
    private final Date createDate;
    private final Date expireDate;
    private final Set<String> roles;
    private SignLevel eidasLevel;

    public SignLevel getEidasLevel() {
        return eidasLevel;
    }

    public void setEidasLevel(SignLevel eidasLevel) {
        this.eidasLevel = eidasLevel;
    }

    public CertificatViewDto(Long id, String title, String fileName, Date createDate, Date expireDate, Set<String> roles) {
        this.id = id;
        this.title = title;
        this.fileName = fileName;
        this.createDate = createDate;
        this.expireDate = expireDate;
        this.roles = Set.copyOf(roles);
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getFileName() {
        return fileName;
    }

    public String getDisplayName() {
        return CertificateSubjectUtils.getDisplayName(fileName);
    }

    public Date getCreateDate() {
        return createDate;
    }

    public Date getExpireDate() {
        return expireDate;
    }

    public Set<String> getRoles() {
        return roles;
    }
}
