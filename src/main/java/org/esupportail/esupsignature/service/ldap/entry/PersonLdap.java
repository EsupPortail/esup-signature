package org.esupportail.esupsignature.service.ldap.entry;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.ldap.odm.annotations.Attribute;

import javax.naming.Name;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PersonLdap {

    private final Map<String, List<String>> customAttributes = new HashMap<>();

    @JsonIgnore
    public Map<String, List<String>> getCustomAttributes() {
        return customAttributes;
    }


	private Name dn;
	private @Attribute(name = "uid") String uid;
	private @Attribute(name = "cn") String cn;
	private @Attribute(name = "sn") String sn;
	private @Attribute(name = "givenName") String givenName;
	private @Attribute(name = "displayName") String displayName;
	private @Attribute(name = "schacDateOfBirth") String schacDateOfBirth;
	private @Attribute(name = "schacPlaceOfBirth") String schacPlaceOfBirth;
	private @Attribute(name = "mail") String mail;
	private @Attribute(name = "md5UserPassword") String md5UserPassword;
	private @Attribute(name = "cryptUserPassword") String cryptUserPassword;
	private @Attribute(name = "shaUserPassword") String shaUserPassword;
	private @Attribute(name = "eduPersonAffiliation") List<String> eduPersonAffiliation;
	private @Attribute(name = "eduPersonPrimaryAffiliation") String eduPersonPrimaryAffiliation;
	private @Attribute(name = "eduPersonPrincipalName") String eduPersonPrincipalName;
	private @Attribute(name = "mailDrop") String mailDrop;
	private @Attribute(name = "mailHost") String mailHost;
	private @Attribute(name = "sambaSID") String sambaSID;
	private @Attribute(name = "sambaPrimaryGroupSID") String sambaPrimaryGroupSID;
	private @Attribute(name = "sambaPwdLastSet") String sambaPwdLastSet;
	private @Attribute(name = "sambaLMPassword") String sambaLMPassword;
	private @Attribute(name = "sambaNTPassword") String sambaNTPassword;
	private @Attribute(name = "sambaAcctFlags") String sambaAcctFlags;
	private @Attribute(name = "homeDirectory") String homeDirectory;
	private @Attribute(name = "uidNumber") String uidNumber;
	private @Attribute(name = "gidNumber") String gidNumber;
	private @Attribute(name = "postalAddress") String postalAddress;
	private @Attribute(name = "facsimileTelephoneNumber") String facsimileTelephoneNumber;
	private @Attribute(name = "telephoneNumber") String telephoneNumber;
	private @Attribute(name = "supannCivilite") String supannCivilite;
	private @Attribute(name = "supannListeRouge") String supannListeRouge;
	private @Attribute(name = "supannEtablissement") String supannEtablissement;
	private @Attribute(name = "supannEntiteAffectation") String supannEntiteAffectation;
	private @Attribute(name = "supannEntiteAffectationPrincipale") String supannEntiteAffectationPrincipale;
	private @Attribute(name = "supannEmpId") String supannEmpId;
	private @Attribute(name = "supannEmpCorps") String supannEmpCorps;
	private @Attribute(name = "supannActivite") String supannActivite;
	private @Attribute(name = "supannAutreTelephone") String supannAutreTelephone;
	private @Attribute(name = "supannCodeINE") String supannCodeINE;
	private @Attribute(name = "supannEtuId") String supannEtuId;
	private @Attribute(name = "supannEtuEtape") String supannEtuEtape;
	private @Attribute(name = "supannEtuAnneeInscription") String supannEtuAnneeInscription;
	private @Attribute(name = "supannEtuSecteurDisciplinaire") String supannEtuSecteurDisciplinaire;
	private @Attribute(name = "supannEtuDiplome") String supannEtuDiplome;
	private @Attribute(name = "supannEtuTypeDiplome") String supannEtuTypeDiplome;
	private @Attribute(name = "supannEtuCursusAnnee") List<String> supannEtuCursusAnnee;
	private @Attribute(name = "supannParrainDN") String supannParrainDN;
	private @Attribute(name = "supannMailPerso") String supannMailPerso;
	private @Attribute(name = "supannAliasLogin") String supannAliasLogin;
	private @Attribute(name = "supannRefId") List<String> supannRefId;
	private @Attribute(name = "supannRoleGenerique") String supannRoleGenerique;
	private @Attribute(name = "supannAutreMail") String supannAutreMail;
	private @Attribute(name = "mailuserquota") Long mailuserquota;
	private @Attribute(name = "title") String title;

	@JsonIgnore
	public Map<String, Object> getAttributes() {
		Map<String, Object> attributes = new HashMap<>();
		attributes.put("uid", uid);
		attributes.put("cn", cn);
		attributes.put("sn", sn);
		attributes.put("givenName", givenName);
		attributes.put("displayName", displayName);
		attributes.put("schacDateOfBirth", schacDateOfBirth);
		attributes.put("schacPlaceOfBirth", schacPlaceOfBirth);
		attributes.put("mail", mail);
		attributes.put("md5UserPassword", md5UserPassword);
		attributes.put("cryptUserPassword", cryptUserPassword);
		attributes.put("shaUserPassword", shaUserPassword);
		attributes.put("eduPersonAffiliation", eduPersonAffiliation);
		attributes.put("eduPersonPrimaryAffiliation", eduPersonPrimaryAffiliation);
		attributes.put("eduPersonPrincipalName", eduPersonPrincipalName);
		attributes.put("mailDrop", mailDrop);
		attributes.put("mailHost", mailHost);
		attributes.put("sambaSID", sambaSID);
		attributes.put("sambaPrimaryGroupSID", sambaPrimaryGroupSID);
		attributes.put("sambaPwdLastSet", sambaPwdLastSet);
		attributes.put("sambaLMPassword", sambaLMPassword);
		attributes.put("sambaNTPassword", sambaNTPassword);
		attributes.put("sambaAcctFlags", sambaAcctFlags);
		attributes.put("homeDirectory", homeDirectory);
		attributes.put("uidNumber", uidNumber);
		attributes.put("gidNumber", gidNumber);
		attributes.put("postalAddress", postalAddress);
		attributes.put("facsimileTelephoneNumber", facsimileTelephoneNumber);
		attributes.put("telephoneNumber", telephoneNumber);
		attributes.put("supannCivilite", supannCivilite);
		attributes.put("supannListeRouge", supannListeRouge);
		attributes.put("supannEtablissement", supannEtablissement);
		attributes.put("supannEntiteAffectation", supannEntiteAffectation);
		attributes.put("supannEntiteAffectationPrincipale", supannEntiteAffectationPrincipale);
		attributes.put("supannEmpId", supannEmpId);
		attributes.put("supannEmpCorps", supannEmpCorps);
		attributes.put("supannActivite", supannActivite);
		attributes.put("supannAutreTelephone", supannAutreTelephone);
		attributes.put("supannCodeINE", supannCodeINE);
		attributes.put("supannEtuId", supannEtuId);
		attributes.put("supannEtuEtape", supannEtuEtape);
		attributes.put("supannEtuAnneeInscription", supannEtuAnneeInscription);
		attributes.put("supannEtuSecteurDisciplinaire", supannEtuSecteurDisciplinaire);
		attributes.put("supannEtuDiplome", supannEtuDiplome);
		attributes.put("supannEtuTypeDiplome", supannEtuTypeDiplome);
		attributes.put("supannEtuCursusAnnee", supannEtuCursusAnnee);
		attributes.put("supannParrainDN", supannParrainDN);
		attributes.put("supannMailPerso", supannMailPerso);
		attributes.put("supannAliasLogin", supannAliasLogin);
		attributes.put("supannRefId", supannRefId);
		attributes.put("supannRoleGenerique", supannRoleGenerique);
		attributes.put("supannAutreMail", supannAutreMail);
		attributes.put("mailuserquota", mailuserquota);
		attributes.put("title", title);
        for (Map.Entry<String, List<String>> entry : customAttributes.entrySet()) {
            if (!attributes.containsKey(entry.getKey())) {
                List<String> values = entry.getValue();
                if (values == null || values.isEmpty()) {
                    attributes.put(entry.getKey(), "");
                } else if (values.size() == 1) {
                    attributes.put(entry.getKey(), values.get(0));
                } else {
                    attributes.put(entry.getKey(), values);
                }
            }
        }
		return attributes;
	}

	public String getUid() {
		return uid;
	}

	public void setUid(String uid) {
		this.uid = uid;
	}

	public String getCn() {
		return cn;
	}

	public void setCn(String cn) {
		this.cn = cn;
	}

	public String getSn() {
		return sn;
	}

	public void setSn(String sn) {
		this.sn = sn;
	}

	public String getGivenName() {
		return givenName;
	}

	public void setGivenName(String givenName) {
		this.givenName = givenName;
	}

	public String getDisplayName() {
		return displayName;
	}

	public void setDisplayName(String displayName) {
		this.displayName = displayName;
	}

	public String getSchacDateOfBirth() {
		return schacDateOfBirth;
	}

	public void setSchacDateOfBirth(String schacDateOfBirth) {
		this.schacDateOfBirth = schacDateOfBirth;
	}

	public String getSchacPlaceOfBirth() {
		return schacPlaceOfBirth;
	}

	public void setSchacPlaceOfBirth(String schacPlaceOfBirth) {
		this.schacPlaceOfBirth = schacPlaceOfBirth;
	}

	public String getMail() {
		return mail;
	}

	public void setMail(String mail) {
		this.mail = mail;
	}

	public String getMd5UserPassword() {
		return md5UserPassword;
	}

	public void setMd5UserPassword(String md5UserPassword) {
		this.md5UserPassword = md5UserPassword;
	}

	public String getCryptUserPassword() {
		return cryptUserPassword;
	}

	public void setCryptUserPassword(String cryptUserPassword) {
		this.cryptUserPassword = cryptUserPassword;
	}

	public String getShaUserPassword() {
		return shaUserPassword;
	}

	public void setShaUserPassword(String shaUserPassword) {
		this.shaUserPassword = shaUserPassword;
	}

	public List<String> getEduPersonAffiliation() {
		return eduPersonAffiliation;
	}

	public void setEduPersonAffiliation(List<String> eduPersonAffiliation) {
		this.eduPersonAffiliation = eduPersonAffiliation;
	}

	public String getEduPersonPrimaryAffiliation() {
		return eduPersonPrimaryAffiliation;
	}

	public void setEduPersonPrimaryAffiliation(String eduPersonPrimaryAffiliation) {
		this.eduPersonPrimaryAffiliation = eduPersonPrimaryAffiliation;
	}

	public String getEduPersonPrincipalName() {
		return eduPersonPrincipalName;
	}

	public void setEduPersonPrincipalName(String eduPersonPrincipalName) {
		this.eduPersonPrincipalName = eduPersonPrincipalName;
	}

	public String getMailDrop() {
		return mailDrop;
	}

	public void setMailDrop(String mailDrop) {
		this.mailDrop = mailDrop;
	}

	public String getMailHost() {
		return mailHost;
	}

	public void setMailHost(String mailHost) {
		this.mailHost = mailHost;
	}

	public String getSambaSID() {
		return sambaSID;
	}

	public void setSambaSID(String sambaSID) {
		this.sambaSID = sambaSID;
	}

	public String getSambaPrimaryGroupSID() {
		return sambaPrimaryGroupSID;
	}

	public void setSambaPrimaryGroupSID(String sambaPrimaryGroupSID) {
		this.sambaPrimaryGroupSID = sambaPrimaryGroupSID;
	}

	public String getSambaPwdLastSet() {
		return sambaPwdLastSet;
	}

	public void setSambaPwdLastSet(String sambaPwdLastSet) {
		this.sambaPwdLastSet = sambaPwdLastSet;
	}

	public String getSambaLMPassword() {
		return sambaLMPassword;
	}

	public void setSambaLMPassword(String sambaLMPassword) {
		this.sambaLMPassword = sambaLMPassword;
	}

	public String getSambaNTPassword() {
		return sambaNTPassword;
	}

	public void setSambaNTPassword(String sambaNTPassword) {
		this.sambaNTPassword = sambaNTPassword;
	}

	public String getSambaAcctFlags() {
		return sambaAcctFlags;
	}

	public void setSambaAcctFlags(String sambaAcctFlags) {
		this.sambaAcctFlags = sambaAcctFlags;
	}

	public String getHomeDirectory() {
		return homeDirectory;
	}

	public void setHomeDirectory(String homeDirectory) {
		this.homeDirectory = homeDirectory;
	}

	public String getUidNumber() {
		return uidNumber;
	}

	public void setUidNumber(String uidNumber) {
		this.uidNumber = uidNumber;
	}

	public String getGidNumber() {
		return gidNumber;
	}

	public void setGidNumber(String gidNumber) {
		this.gidNumber = gidNumber;
	}

	public String getPostalAddress() {
		return postalAddress;
	}

	public void setPostalAddress(String postalAddress) {
		this.postalAddress = postalAddress;
	}

	public String getFacsimileTelephoneNumber() {
		return facsimileTelephoneNumber;
	}

	public void setFacsimileTelephoneNumber(String facsimileTelephoneNumber) {
		this.facsimileTelephoneNumber = facsimileTelephoneNumber;
	}

	public String getTelephoneNumber() {
		return telephoneNumber;
	}

	public void setTelephoneNumber(String telephoneNumber) {
		this.telephoneNumber = telephoneNumber;
	}

	public String getSupannCivilite() {
		return supannCivilite;
	}

	public void setSupannCivilite(String supannCivilite) {
		this.supannCivilite = supannCivilite;
	}

	public String getSupannListeRouge() {
		return supannListeRouge;
	}

	public void setSupannListeRouge(String supannListeRouge) {
		this.supannListeRouge = supannListeRouge;
	}

	public String getSupannEtablissement() {
		return supannEtablissement;
	}

	public void setSupannEtablissement(String supannEtablissement) {
		this.supannEtablissement = supannEtablissement;
	}

	public String getSupannEntiteAffectation() {
		return supannEntiteAffectation;
	}

	public void setSupannEntiteAffectation(String supannEntiteAffectation) {
		this.supannEntiteAffectation = supannEntiteAffectation;
	}

	public String getSupannEntiteAffectationPrincipale() {
		return supannEntiteAffectationPrincipale;
	}

	public void setSupannEntiteAffectationPrincipale(String supannEntiteAffectationPrincipale) {
		this.supannEntiteAffectationPrincipale = supannEntiteAffectationPrincipale;
	}

	public String getSupannEmpId() {
		return supannEmpId;
	}

	public void setSupannEmpId(String supannEmpId) {
		this.supannEmpId = supannEmpId;
	}

	public String getSupannEmpCorps() {
		return supannEmpCorps;
	}

	public void setSupannEmpCorps(String supannEmpCorps) {
		this.supannEmpCorps = supannEmpCorps;
	}

	public String getSupannActivite() {
		return supannActivite;
	}

	public void setSupannActivite(String supannActivite) {
		this.supannActivite = supannActivite;
	}

	public String getSupannAutreTelephone() {
		return supannAutreTelephone;
	}

	public void setSupannAutreTelephone(String supannAutreTelephone) {
		this.supannAutreTelephone = supannAutreTelephone;
	}

	public String getSupannCodeINE() {
		return supannCodeINE;
	}

	public void setSupannCodeINE(String supannCodeINE) {
		this.supannCodeINE = supannCodeINE;
	}

	public String getSupannEtuId() {
		return supannEtuId;
	}

	public void setSupannEtuId(String supannEtuId) {
		this.supannEtuId = supannEtuId;
	}

	public String getSupannEtuEtape() {
		return supannEtuEtape;
	}

	public void setSupannEtuEtape(String supannEtuEtape) {
		this.supannEtuEtape = supannEtuEtape;
	}

	public String getSupannEtuAnneeInscription() {
		return supannEtuAnneeInscription;
	}

	public void setSupannEtuAnneeInscription(String supannEtuAnneeInscription) {
		this.supannEtuAnneeInscription = supannEtuAnneeInscription;
	}

	public String getSupannEtuSecteurDisciplinaire() {
		return supannEtuSecteurDisciplinaire;
	}

	public void setSupannEtuSecteurDisciplinaire(String supannEtuSecteurDisciplinaire) {
		this.supannEtuSecteurDisciplinaire = supannEtuSecteurDisciplinaire;
	}

	public String getSupannEtuDiplome() {
		return supannEtuDiplome;
	}

	public void setSupannEtuDiplome(String supannEtuDiplome) {
		this.supannEtuDiplome = supannEtuDiplome;
	}

	public String getSupannEtuTypeDiplome() {
		return supannEtuTypeDiplome;
	}

	public void setSupannEtuTypeDiplome(String supannEtuTypeDiplome) {
		this.supannEtuTypeDiplome = supannEtuTypeDiplome;
	}

	public List<String> getSupannEtuCursusAnnee() {
		return supannEtuCursusAnnee;
	}

	public void setSupannEtuCursusAnnee(List<String> supannEtuCursusAnnee) {
		this.supannEtuCursusAnnee = supannEtuCursusAnnee;
	}

	public String getSupannParrainDN() {
		return supannParrainDN;
	}

	public void setSupannParrainDN(String supannParrainDN) {
		this.supannParrainDN = supannParrainDN;
	}

	public String getSupannMailPerso() {
		return supannMailPerso;
	}

	public void setSupannMailPerso(String supannMailPerso) {
		this.supannMailPerso = supannMailPerso;
	}

	public String getSupannAliasLogin() {
		return supannAliasLogin;
	}

	public void setSupannAliasLogin(String supannAliasLogin) {
		this.supannAliasLogin = supannAliasLogin;
	}

	public List<String> getSupannRefId() {
		return supannRefId;
	}

	public void setSupannRefId(List<String> supannRefId) {
		this.supannRefId = supannRefId;
	}

	public String getSupannRoleGenerique() {
		return supannRoleGenerique;
	}

	public void setSupannRoleGenerique(String supannRoleGenerique) {
		this.supannRoleGenerique = supannRoleGenerique;
	}

	public String getSupannAutreMail() {
		return supannAutreMail;
	}

	public void setSupannAutreMail(String supannAutreMail) {
		this.supannAutreMail = supannAutreMail;
	}

	public Long getMailuserquota() {
		return mailuserquota;
	}

	public void setMailuserquota(Long mailuserquota) {
		this.mailuserquota = mailuserquota;
	}

	public String getTitle() {
		return title;
	}

	public void setTitle(String title) {
		this.title = title;
	}
}
	
	
