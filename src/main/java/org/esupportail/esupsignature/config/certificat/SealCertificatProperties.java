package org.esupportail.esupsignature.config.certificat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import org.esupportail.esupsignature.service.utils.sign.CertificateSubjectUtils;
import org.esupportail.esupsignature.entity.enums.SignLevel;

import java.util.ArrayList;
import java.util.List;

public class SealCertificatProperties {


    public String sealCertificatName;

    /**
     * Titre ou description du certificat cachet.
     */
    private String sealCertificatTitle;

    /**
     *  Type de certificat cachet (PKCS11, PKCS12, OPENSC)
     */
    private TokenType sealCertificatType;

    public enum TokenType {
        PKCS11, PKCS12, OPENSC
    }

    /**
     *  Emplacement du certificat cachet (actif pour PKCS12)
     */
    private String sealCertificatFile;

    /**
     *  Pilote du certificat cachet
     */
    private String sealCertificatDriver;

    /**
     *  Pin du certificat cachet
     */
    private String sealCertificatPin = "";


    /**
     * Identifiant de l'emplacement (slot) utilisé pour accéder au certificat cachet.
     * Cet identifiant représente l'index ou le numéro du slot matériel ou logiciel
     * Lancer pkcs11-tool -L (présent après installation d'OpenSC) pour obtenir la liste des slots
     */
    private Integer sealCertificatSlotId;

    /**
     * Propriété qui désigne une référence ou un lien vers un certificat cachet secondaire,
     * utilisé comme certificat de substitution ou de secours.
     */
    private String sealSpareOf = "";

    /**
     * Autoriser les utilisateurs externes à utiliser ce certificat cachet sur un document déjà signé.
     */
    private Boolean sealForExternals = false;

    @JsonIgnore
    private boolean sealForExternalsConfigured;

    private List<String> roles = new ArrayList<>();

    @JsonIgnore
    public DSSPrivateKeyEntry dssPrivateKeyEntry;

    public boolean eIDasValidity = false;

    @JsonIgnore
    private SignLevel eidasLevel;

    public SignLevel getEidasLevel() {
        return eidasLevel;
    }

    public void setEidasLevel(SignLevel eidasLevel) {
        this.eidasLevel = eidasLevel;
    }

    public SealCertificatProperties() {
    }

    public SealCertificatProperties(String sealCertificatTitle, TokenType sealCertificatType, String sealCertificatFile, String sealCertificatDriver, String sealCertificatPin) {
        this.sealCertificatTitle = sealCertificatTitle;
        this.sealCertificatType = sealCertificatType;
        this.sealCertificatFile = sealCertificatFile;
        this.sealCertificatDriver = sealCertificatDriver;
        this.sealCertificatPin = sealCertificatPin;
        this.sealCertificatSlotId = 0;
        this.roles = List.of("ROLE_SEAL");
    }

    public String getSealCertificatName() {
        return sealCertificatName;
    }

    @JsonIgnore
    public String getCertificateSubject() {
        if (dssPrivateKeyEntry != null && dssPrivateKeyEntry.getCertificate() != null) {
            return dssPrivateKeyEntry.getCertificate().getSubject().getPrincipal().getName();
        }
        return null;
    }

    @JsonIgnore
    public String getDisplayName() {
        return CertificateSubjectUtils.getDisplayName(getCertificateSubject());
    }

    public String getSealCertificatTitle() {
        return sealCertificatTitle;
    }

    public void setSealCertificatTitle(String sealCertificatTitle) {
        this.sealCertificatTitle = sealCertificatTitle;
    }

    public TokenType getSealCertificatType() {
        return sealCertificatType;
    }

    public void setSealCertificatType(TokenType sealCertificatType) {
        this.sealCertificatType = sealCertificatType;
    }

    public String getSealCertificatFile() {
        return sealCertificatFile;
    }

    public void setSealCertificatFile(String sealCertificatFile) {
        this.sealCertificatFile = sealCertificatFile;
    }

    public String getSealCertificatDriver() {
        return sealCertificatDriver;
    }

    public void setSealCertificatDriver(String sealCertificatDriver) {
        this.sealCertificatDriver = sealCertificatDriver;
    }

    public String getSealCertificatPin() {
        return sealCertificatPin;
    }

    public void setSealCertificatPin(String sealCertificatPin) {
        this.sealCertificatPin = sealCertificatPin;
    }

    public Integer getSealCertificatSlotId() {
        return sealCertificatSlotId;
    }

    public void setSealCertificatSlotId(Integer sealCertificatSlotId) {
        this.sealCertificatSlotId = sealCertificatSlotId;
    }

    public String getSealSpareOf() {
        return sealSpareOf;
    }

    public void setSealSpareOf(String sealSpareOf) {
        this.sealSpareOf = sealSpareOf;
    }

    public Boolean getSealForExternals() {
        return sealForExternals;
    }

    public void setSealForExternals(Boolean sealForExternals) {
        this.sealForExternals = Boolean.TRUE.equals(sealForExternals);
        this.sealForExternalsConfigured = true;
    }

    @JsonIgnore
    public boolean isSealForExternalsConfigured() {
        return sealForExternalsConfigured;
    }

    public List<String> getRoles() {
        return roles;
    }

    public void setRoles(List<String> roles) {
        this.roles = roles;
    }

    public DSSPrivateKeyEntry getDssPrivateKeyEntry() {
        return dssPrivateKeyEntry;
    }

    public boolean containsRole(List<String> userRoles) {
        return roles.stream().anyMatch(userRoles::contains);
    }

}
