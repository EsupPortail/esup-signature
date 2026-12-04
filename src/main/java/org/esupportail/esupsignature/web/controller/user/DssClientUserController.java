package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dssclient.dto.DssClientDeviceDto;
import org.esupportail.esupsignature.dssclient.dto.DssClientPairingCodeResponse;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.springframework.http.ResponseEntity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Controller
public class DssClientUserController {

    private final DssClientDeviceService deviceService;
    private final DssClientConnectionRegistry connectionRegistry;

    public DssClientUserController(DssClientDeviceService deviceService, DssClientConnectionRegistry connectionRegistry) {
        this.deviceService = deviceService;
        this.connectionRegistry = connectionRegistry;
    }

    @GetMapping({"/user/dss-client", "/user/users/sections/appareils"})
    public String index(@ModelAttribute("authUserEppn") String authUserEppn, Model model,
                        @RequestHeader(value = "HX-Request", defaultValue = "false") boolean htmxRequest) {
        if (!htmxRequest) return "redirect:/user/users#appareils";
        model.addAttribute("activeMenu", "user");
        model.addAttribute("paramMenu", "dss-client");
        model.addAttribute("devices", listDeviceDtos(authUserEppn));
        return "user/dss-client/index :: panel";
    }

    @GetMapping("/user/users/sections/appareils/list")
    public String deviceList(@ModelAttribute("authUserEppn") String authUserEppn, Model model) {
        model.addAttribute("devices", listDeviceDtos(authUserEppn));
        return "user/dss-client/index :: devices";
    }

    @PostMapping({"/user/dss-client/pairing-code", "/user/users/devices/pairing-code"})
    @ResponseBody
    public DssClientPairingCodeResponse pairingCode(@ModelAttribute("authUserEppn") String authUserEppn) {
        return deviceService.createPairingCode(authUserEppn);
    }

    @GetMapping({"/user/dss-client/devices", "/user/users/devices"})
    @ResponseBody
    public List<DssClientDeviceDto> devices(@ModelAttribute("authUserEppn") String authUserEppn) {
        return listDeviceDtos(authUserEppn);
    }

    @PostMapping("/user/dss-client/devices/{deviceId}/revoke")
    @ResponseBody
    public void revoke(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable String deviceId) {
        // Check ownership before touching the WebSocket registry. Otherwise a user
        // knowing another device UUID could disconnect it despite the later DB check.
        deviceService.requireOwnedDevice(authUserEppn, deviceId);
        try {
            connectionRegistry.send(deviceId, java.util.Map.of("type", "device_revoked"));
        } catch (RuntimeException ignored) {
            // Already disconnected: deletion in database is authoritative.
        }
        connectionRegistry.unregisterDevice(deviceId);
        deviceService.revokeDevice(authUserEppn, deviceId);
    }

    @PostMapping("/user/dss-client/devices/{deviceId}/cleanup")
    @ResponseBody
    public void cleanup(@ModelAttribute("authUserEppn") String authUserEppn, @PathVariable String deviceId) {
        deviceService.deleteRevokedDevice(authUserEppn, deviceId);
    }

    @PostMapping({"/user/dss-client/devices/{deviceId}/approve", "/user/users/devices/{deviceId}/approve"})
    @ResponseBody
    public ResponseEntity<Map<String, String>> approve(@ModelAttribute("authUserEppn") String authUserEppn,
                                                       @PathVariable String deviceId,
                                                       @RequestParam String approvalCode) {
        try {
            deviceService.approveDevice(authUserEppn, deviceId, approvalCode);
            return ResponseEntity.ok(Map.of("status", "approved"));
        } catch (EsupSignatureRuntimeException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/user/users/devices/{deviceId}/revoke")
    public ModelAndView revokeInSettings(@ModelAttribute("authUserEppn") String authUserEppn,
                                        @PathVariable String deviceId, HttpServletRequest request,
                                        RedirectAttributes redirectAttributes) {
        revoke(authUserEppn, deviceId);
        return UserSettingsResponse.complete(request, redirectAttributes, "redirect:/user/users#appareils", "settings.operation.deviceRevoked");
    }

    @PostMapping("/user/users/devices/{deviceId}/cleanup")
    public ModelAndView cleanupInSettings(@ModelAttribute("authUserEppn") String authUserEppn,
                                         @PathVariable String deviceId, HttpServletRequest request,
                                         RedirectAttributes redirectAttributes) {
        cleanup(authUserEppn, deviceId);
        return UserSettingsResponse.complete(request, redirectAttributes, "redirect:/user/users#appareils", "settings.operation.deviceDeleted");
    }

    private List<DssClientDeviceDto> listDeviceDtos(String authUserEppn) {
        return deviceService.listDevices(authUserEppn).stream()
                .map(device -> DssClientDeviceDto.from(device, connectionRegistry.isConnected(device.getDeviceId())))
                .toList();
    }
}
