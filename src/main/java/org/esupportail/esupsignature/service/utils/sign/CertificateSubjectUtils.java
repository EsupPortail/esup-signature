package org.esupportail.esupsignature.service.utils.sign;

import java.util.ArrayList;
import java.util.List;

import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;

public final class CertificateSubjectUtils {

    private CertificateSubjectUtils() {
    }

    public static List<String> getDistinguishedNameLines(String subject) {
        if (subject == null || subject.isBlank()) {
            return List.of();
        }
        try {
            List<String> lines = new ArrayList<>();
            for (Rdn rdn : new LdapName(subject).getRdns().reversed()) {
                lines.add(rdn.toString());
            }
            return lines;
        } catch (NamingException e) {
            return List.of(subject);
        }
    }

    public static String getDisplayName(String subject) {
        if (subject == null || subject.isBlank()) {
            return subject;
        }

        try {
            for (Rdn rdn : new LdapName(subject).getRdns().reversed()) {
                Attribute commonName = rdn.toAttributes().get("CN");
                if (commonName != null && commonName.get() instanceof String name && !name.isBlank()) {
                    return name;
                }
            }
        } catch (NamingException e) {
            // Older entries may contain a filename instead of a distinguished name.
        }
        return subject;
    }
}
