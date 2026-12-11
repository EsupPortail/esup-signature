package org.esupportail.esupsignature.web.controller;

import org.esupportail.esupsignature.dssclient.dto.DssClientHelloMessage;
import org.esupportail.esupsignature.dssclient.dto.DssClientPairRequest;
import org.esupportail.esupsignature.dssclient.dto.DssClientPairResponse;
import org.esupportail.esupsignature.dssclient.service.DssClientConnectionRegistry;
import org.esupportail.esupsignature.dssclient.service.DssClientDeviceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/dss-client/api")
public class DssClientApiController {

    private final DssClientDeviceService deviceService;
    private final DssClientConnectionRegistry connectionRegistry;

    public DssClientApiController(DssClientDeviceService deviceService, DssClientConnectionRegistry connectionRegistry) {
        this.deviceService = deviceService;
        this.connectionRegistry = connectionRegistry;
    }

    @PostMapping("/pair")
    public ResponseEntity<DssClientPairResponse> pair(@RequestBody DssClientPairRequest request) {
        DssClientDeviceService.PairingResult result = deviceService.pairClient(request.getPairingUrlOrCode(), request);
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(new DssClientPairResponse(result.deviceId(), result.secret(), result.websocketUrl()));
    }

    @PostMapping("/revoke")
    public ResponseEntity<Void> revoke(@RequestBody DssClientHelloMessage request) {
        return deviceService.revokeAuthenticatedDevice(request)
                .map(device -> {
                    connectionRegistry.unregisterDevice(device.deviceId());
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }
}
