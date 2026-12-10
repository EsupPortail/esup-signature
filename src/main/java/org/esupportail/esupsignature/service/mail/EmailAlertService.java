package org.esupportail.esupsignature.service.mail;

import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureMailException;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EmailAlertService {

    private final UserRepository userRepository;
    private final UserService userService;
    private final SignBookService signBookService;

    public EmailAlertService(UserRepository userRepository, UserService userService, SignBookService signBookService) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.signBookService = signBookService;
    }

    public List<Long> findUserIds(long lastProcessedId, Pageable pageable) {
        return userRepository.findIdsForEmailAlerts(lastProcessedId, pageable);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sendIfDue(Long userId) throws EsupSignatureMailException {
        User user = userRepository.findById(userId).orElse(null);
        if (user != null && user.getUserType() != null
                && !UserType.external.equals(user.getUserType())
                && !UserType.system.equals(user.getUserType())
                && !UserType.group.equals(user.getUserType())
                && user.getEmail() != null && !user.getEmail().isBlank()
                && userService.checkEmailAlert(user)) {
            signBookService.sendEmailAlertSummary(user.getEppn());
        }
    }
}
