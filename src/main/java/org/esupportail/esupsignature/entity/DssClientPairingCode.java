package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;

import java.util.Date;

@Entity
@Table(name = "dss_client_pairing_code", indexes = {
        @Index(name = "idx_dss_client_pairing_code_hash", columnList = "codeHash", unique = true),
        @Index(name = "idx_dss_client_pairing_code_user", columnList = "user_id")
})
public class DssClientPairingCode {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private User user;

    @JsonIgnore
    @Column(nullable = false, unique = true, length = 128)
    private String codeHash;

    private Date createdDate = new Date();

    private Date expiresDate;

    private Date consumedDate;

    private boolean consumed;

    @ManyToOne(fetch = FetchType.LAZY)
    private DssClientDevice device;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public void setCodeHash(String codeHash) {
        this.codeHash = codeHash;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }

    public Date getExpiresDate() {
        return expiresDate;
    }

    public void setExpiresDate(Date expiresDate) {
        this.expiresDate = expiresDate;
    }

    public Date getConsumedDate() {
        return consumedDate;
    }

    public void setConsumedDate(Date consumedDate) {
        this.consumedDate = consumedDate;
    }

    public boolean isConsumed() {
        return consumed;
    }

    public void setConsumed(boolean consumed) {
        this.consumed = consumed;
    }

    public DssClientDevice getDevice() {
        return device;
    }

    public void setDevice(DssClientDevice device) {
        this.device = device;
    }
}
