package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

class DssClientUserControllerTest {

    @Test
    void foreignDeviceIsNotDisconnectedBeforeOwnershipCheck() {
        DssClientDeviceService devices = mock(DssClientDeviceService.class);
        DssClientConnectionRegistry connections = mock(DssClientConnectionRegistry.class);
        doThrow(new EsupSignatureRuntimeException("Client introuvable"))
                .when(devices).requireOwnedDevice("attacker", "foreign-device");
        DssClientUserController controller = new DssClientUserController(devices, connections);

        assertThatThrownBy(() -> controller.revoke("attacker", "foreign-device"))
                .isInstanceOf(EsupSignatureRuntimeException.class);

        verifyNoInteractions(connections);
        verify(devices, never()).revokeDevice(anyString(), anyString());
    }
    @Test
    void previousDevicePageRedirectsToTheSingleWorkspace() throws Exception {
        DssClientUserController controller = new DssClientUserController(mock(DssClientDeviceService.class), mock(DssClientConnectionRegistry.class));
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockMvc.perform(get("/user/dss-client"))
                .andExpect(redirectedUrl("/user/users#appareils"));
    }

    @Test
    void workspaceRevocationKeepsOwnershipChecksAndReturnsHtmlFeedback() throws Exception {
        DssClientDeviceService devices = mock(DssClientDeviceService.class);
        DssClientConnectionRegistry connections = mock(DssClientConnectionRegistry.class);
        DssClientUserController controller = new DssClientUserController(devices, connections);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockMvc.perform(post("/user/users/devices/device/revoke")
                        .flashAttr("authUserEppn", "owner").header("X-ES-Settings", "true"))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/users/settings-result :: result"));
        InOrder order = inOrder(devices, connections);
        order.verify(devices).requireOwnedDevice("owner", "device");
        order.verify(connections).send(eq("device"), any());
        order.verify(connections).unregisterDevice("device");
        order.verify(devices).revokeDevice("owner", "device");
    }

}
