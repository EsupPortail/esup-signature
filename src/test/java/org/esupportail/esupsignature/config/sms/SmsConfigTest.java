package org.esupportail.esupsignature.config.sms;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SmsConfigTest {

    @ParameterizedTest
    @ValueSource(strings = {"EMAIL", "UNKNOWN"})
    void rejectsEmailOrMissingProviderWhenSmsIsRequired(String channel) {
        SmsProperties properties = new SmsProperties();
        properties.setEnableSms(true);
        properties.setServiceName(channel);
        assertThatThrownBy(() -> config(true, properties).smsService())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("global.sms-required=true");
    }

    @Test
    void rejectsDisabledDeliveryWhenSmsIsRequired() {
        SmsProperties properties = new SmsProperties();
        properties.setServiceName("SMSU");
        assertThatThrownBy(() -> config(true, properties).smsService())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("sms.enable-sms=true");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SMSU", "OVH"})
    void acceptsEnabledSmsProvider(String channel) {
        SmsProperties properties = new SmsProperties();
        properties.setEnableSms(true);
        properties.setServiceName(channel);
        SmsService service = mock(SmsService.class);
        when(service.getName()).thenReturn(channel);
        SmsConfig config = config(true, properties, List.of(service));
        assertThat(config.smsService()).isSameAs(service);
    }

    @Test
    void allowsDisabledSmsForEmailFallback() {
        assertThat(config(false, new SmsProperties()).smsService()).isNull();
    }

    private SmsConfig config(boolean smsRequired, SmsProperties properties) {
        return config(smsRequired, properties, List.of());
    }

    private SmsConfig config(boolean smsRequired, SmsProperties properties, List<SmsService> smsServices) {
        GlobalProperties global = new GlobalProperties();
        global.setSmsRequired(smsRequired);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        return new SmsConfig(properties, global, messages, smsServices);
    }
}
