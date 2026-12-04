package org.esupportail.esupsignature.service.utils.sign;

import eu.europa.esig.dss.model.DSSException;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.junit.jupiter.api.Test;

import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenSCSignatureTokenTest {

    @Test
    void tokenNotPresentDoesNotTryOtherCertificateIds() {
        SignProperties properties = new SignProperties();
        properties.setOpenscCommandCertId("0001");
        MissingToken openSCToken = new MissingToken(properties);

        assertThatThrownBy(openSCToken::getKey)
                .isInstanceOf(DSSException.class)
                .hasMessageContaining("CKR_TOKEN_NOT_PRESENT");

        assertThat(openSCToken.commands).hasSize(1);
        assertThat(openSCToken.commands.getFirst()).contains("--id '0001'");
    }

    private static class MissingToken extends OpenSCSignatureToken {

        private final List<String> commands = new ArrayList<>();

        private MissingToken(SignProperties properties) {
            super(new KeyStore.PasswordProtection("1234".toCharArray()), properties, null, 0);
        }

        @Override
        public byte[] launchProcess(String command, boolean logError) throws DSSException {
            commands.add(command);
            throw new DSSException("PKCS11 function C_OpenSession failed: rv = CKR_TOKEN_NOT_PRESENT (0xe0)");
        }
    }
}
