package org.esupportail.esupsignature.web.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.esupportail.esupsignature.web.controller.admin.SignRequestAdminController;
import org.esupportail.esupsignature.web.controller.user.DataController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class LegacyDocumentRoutesTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(
                    new SignRequestAdminController(null, null, null, new ObjectMapper()),
                    new DataController(null, null, null, null, new ObjectMapper(), null))
            .build();

    @ParameterizedTest
    @ValueSource(strings = {"/admin/signrequests/getfile/7", "/user/datas/forms/7/get-image"})
    void legacyDocumentRoutesAreNoLongerMapped(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isNotFound())
                .andExpect(result -> assertNull(result.getHandler()));
    }

    @Test
    void adminListingRemainsAvailable() throws Exception {
        mockMvc.perform(get("/admin/signrequests?statusFilter=pending"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/signbooks?statusFilter=pending"));
    }
}
