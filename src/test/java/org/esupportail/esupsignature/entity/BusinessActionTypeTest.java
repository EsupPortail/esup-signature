package org.esupportail.esupsignature.entity;

import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessActionTypeTest {

    @Test
    void everyBusinessActionTypeHasAnI18nLabel() {
        ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", Locale.FRENCH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));

        for (BusinessActionType type : BusinessActionType.values()) {
            assertThat(messages.getString(type.getMessageKey())).isNotBlank();
        }
    }
}
