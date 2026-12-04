package org.esupportail.esupsignature.dssclient.dto;

import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;

import java.util.Date;

public class DssClientDeviceDto {
    private String deviceId;
    private String displayName;
    private String hostname;
    private String os;
    private String clientVersion;
    private DssClientDeviceStatus status;
    private Date createdDate;
    private Date lastSeenDate;
    private Date revokedDate;
    private String revokedReason;
    private boolean connected;

    public static DssClientDeviceDto from(DssClientDevice device, boolean connected) {
        DssClientDeviceDto dto = new DssClientDeviceDto();
        dto.deviceId = device.getDeviceId();
        dto.displayName = device.getDisplayName();
        dto.hostname = device.getHostname();
        dto.os = device.getOs();
        dto.clientVersion = device.getClientVersion();
        dto.status = device.getStatus();
        dto.createdDate = device.getCreatedDate();
        dto.lastSeenDate = device.getLastSeenDate();
        dto.revokedDate = device.getRevokedDate();
        dto.revokedReason = device.getRevokedReason();
        dto.connected = connected;
        return dto;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getHostname() {
        return hostname;
    }

    public String getOs() {
        return os;
    }

    public String getClientVersion() {
        return clientVersion;
    }

    public DssClientDeviceStatus getStatus() {
        return status;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public Date getLastSeenDate() {
        return lastSeenDate;
    }

    public Date getRevokedDate() {
        return revokedDate;
    }

    public String getRevokedReason() {
        return revokedReason;
    }

    public boolean isConnected() {
        return connected;
    }
}
