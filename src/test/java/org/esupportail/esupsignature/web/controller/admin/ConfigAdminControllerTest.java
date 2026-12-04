package org.esupportail.esupsignature.web.controller.admin;

import org.esupportail.esupsignature.service.ConfigService;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class ConfigAdminControllerTest {

    @ParameterizedTest
    @CsvSource({"true,true", "false,false", "'',"})
    void wizardVisibilityFormSendsItsValueToTheController(String value, Boolean expected) throws Exception {
        String template = Files.readString(Path.of("src/main/resources/templates/admin/configs/list.html"));
        Element select = Jsoup.parse(template).selectFirst("#es-id-config-wizard-workflow-visibility");
        assertThat(select).isNotNull();
        assertThat(select.select("option").eachAttr("value")).contains(value);
        ConfigService configService = mock(ConfigService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ConfigAdminController(configService, null, null, null)).build();

        mvc.perform(post("/admin/configs/update-hide-wizard-workflow").param(select.attr("name"), value))
                .andExpect(redirectedUrl("/admin/configs"));

        verify(configService).updateHideWizardWorkflow(expected);
    }

    @ParameterizedTest
    @CsvSource({"false,''", "true,"})
    void roleExceptionsDistinguishAnEmptyOverrideFromInheritance(boolean inherit, String expected) throws Exception {
        ConfigService configService = mock(ConfigService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ConfigAdminController(configService, null, null, null)).build();

        mvc.perform(post("/admin/configs/update-hide-auto-sign-except-roles")
                        .param("inherit", Boolean.toString(inherit)).param("roles", ""))
                .andExpect(redirectedUrl("/admin/configs#es-id-config-auto-sign-role-exceptions"));

        verify(configService).updateHideAutoSignExceptRoles(expected);
    }

    @ParameterizedTest
    @CsvSource({"0,0,true", "'',,true", "-1,-1,false"})
    void reminderFormBindsZeroAndInheritsWhenEmpty(String value, Integer hours, boolean accepted) throws Exception {
        ConfigService configService = mock(ConfigService.class);
        when(configService.updateHoursBeforeRefreshNotif(hours)).thenReturn(accepted);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ConfigAdminController(configService, null, null, null)).build();

        ResultActions result = mvc.perform(
                        post("/admin/configs/update-hours-before-refresh-notif").param("hoursBeforeRefreshNotif", value))
                .andExpect(redirectedUrl("/admin/configs#es-id-config-hours-before-refresh-notif-settings"));
        if(accepted) {
            result.andExpect(flash().attributeCount(0));
        } else {
            result.andExpect(flash().attribute("invalidHoursBeforeRefreshNotif", true));
        }
        verify(configService).updateHoursBeforeRefreshNotif(hours);
    }
}
