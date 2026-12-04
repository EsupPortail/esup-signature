package org.esupportail.esupsignature.repository;

import jakarta.persistence.LockModeType;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.entity.DssClientPairingCode;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.CrudRepository;

import java.util.List;
import java.util.Optional;

public interface DssClientPairingCodeRepository extends CrudRepository<DssClientPairingCode, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DssClientPairingCode> findByCodeHash(String codeHash);
    List<DssClientPairingCode> findByDevice(DssClientDevice device);
}
