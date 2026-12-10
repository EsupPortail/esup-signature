package org.esupportail.esupsignature.service.scheduler;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dss.service.DSSService;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.security.TrustedDomainService;
import org.esupportail.esupsignature.service.utils.AnonymizeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Async;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class TaskService {

    private static final int CLEAN_BATCH_SIZE = 100;

    private static final Logger logger = LoggerFactory.getLogger(TaskService.class);

    private final GlobalProperties globalProperties;
    private final DSSService dssService;
    private final TrustedDomainService trustedDomainService;
    private final UserService userService;
    private final AnonymizeService anonymizeService;
    private final SignBookService signBookService;
    private final SignBookRepository signBookRepository;

    public TaskService(GlobalProperties globalProperties, ObjectProvider<DSSService> dssServiceObjectProvider,
                       TrustedDomainService trustedDomainService, UserService userService, AnonymizeService anonymizeService,
                       SignBookService signBookService, SignBookRepository signBookRepository) {
        this.globalProperties = globalProperties;
        this.dssService = dssServiceObjectProvider.getIfAvailable();
        this.trustedDomainService = trustedDomainService;
        this.userService = userService;
        this.anonymizeService = anonymizeService;
        this.signBookService = signBookService;
        this.signBookRepository = signBookRepository;
        for (Task task : Task.values()) {
            activities.put(task, new TaskActivity());
        }
    }

    public enum Task {
        archive("archive", true),
        clean("clean", true),
        cleanUploadingSignBooks("clean-uploading-sign-books", false),
        dssRefresh("dss-refresh", false),
        trustedDomainsRefresh(null, false),
        anonymizeUsers(null, false);

        private final String action;
        private final boolean stoppable;

        Task(String action, boolean stoppable) {
            this.action = action;
            this.stoppable = stoppable;
        }

        public String getAction() {
            return action;
        }

        public boolean isStoppable() {
            return stoppable;
        }
    }

    private final Map<Task, TaskActivity> activities = new EnumMap<>(Task.class);

    public Map<Task, TaskActivity.Snapshot> getActivities() {
        Map<Task, TaskActivity.Snapshot> snapshots = new EnumMap<>(Task.class);
        activities.forEach((task, activity) -> snapshots.put(task, activity.snapshot()));
        return snapshots;
    }

    public boolean isAvailable(Task task) {
        return switch (task) {
            case clean -> globalProperties.getDelayBeforeCleaning() > -1 || globalProperties.getTrashKeepDelay() > -1;
            case dssRefresh -> dssService != null;
            case trustedDomainsRefresh -> trustedDomainService.isRefreshConfigured();
            case anonymizeUsers -> globalProperties.getDelayBeforeAnonymization() != null
                    && globalProperties.getDelayBeforeAnonymization() > 0;
            default -> true;
        };
    }

    public boolean requestStop(Task task) {
        return task.isStoppable() && activities.get(task).requestStop();
    }

    /**
     * Initialise une tâche asynchrone pour nettoyer les archives et les éléments supprimés
     * conformément aux politiques définies.
     *
     * Cette méthode effectue deux nettoyages distincts :
     * 1. Les archives : Les objets `SignBook` dont le statut est `archived` sont nettoyés.
     * 2. La corbeille : Les objets `SignBook` marqués comme supprimés sont définitivement
     *    effacés s'ils dépassent le délai défini dans `globalProperties.getTrashKeepDelay()`.
     *
     * Conditions :
     * - Le délai de nettoyage des archives (`globalProperties.getDelayBeforeCleaning()`) doit
     *   être supérieur ou égal à zéro.
     * - Le délai de garde des éléments supprimés (`globalProperties.getTrashKeepDelay()`) doit
     *   être supérieur ou égal à zéro pour déclencher le nettoyage de la corbeille.
     *
     * Journalisation :
     * - Début et fin des processus de nettoyage.
     * - Progrès et arrêt éventuel de chaque tâche.
     * - Nombre d'éléments nettoyés pour les archives et la corbeille.
     */
    @Async
    public void initCleanning(String userEppn) {
        if (isAvailable(Task.clean)) {
            activities.get(Task.clean).run(() -> clean(userEppn));
        }
    }

    private void clean(String userEppn) {
        TaskActivity activity = activities.get(Task.clean);
        if (globalProperties.getDelayBeforeCleaning() > -1) {
            logger.info("start cleanning archives");
            long lastProcessedId = 0;
            List<SignBook> signBooks;
            int i = 0;
            do {
                if (activity.isStopping()) {
                    return;
                }
                signBooks = signBookRepository.findByArchiveStatusAndIdGreaterThanOrderByIdAsc(
                        ArchiveStatus.archived, lastProcessedId, PageRequest.of(0, CLEAN_BATCH_SIZE));
                for (SignBook signBook : signBooks) {
                    if (activity.isStopping()) {
                        return;
                    }
                    logger.info("clean signbook : " + signBook.getId());
                    signBookService.cleanFiles(signBook.getId(), userEppn);
                    lastProcessedId = signBook.getId();
                    i++;
                }
            } while (signBooks.size() == CLEAN_BATCH_SIZE);
            logger.info(i + " achived item are cleaned");
        } else {
            logger.debug("cleaning documents was skipped because neg value");
        }
        if(globalProperties.getTrashKeepDelay() > -1) {
            logger.info("start cleanning trashes");
            long lastProcessedId = 0;
            List<SignBook> signBooks;
            int i = 0;
            do {
                if (activity.isStopping()) {
                    return;
                }
                signBooks = signBookRepository.findByDeletedIsTrueAndIdGreaterThanOrderByIdAsc(
                        lastProcessedId, PageRequest.of(0, CLEAN_BATCH_SIZE));
                for (SignBook signBook : signBooks) {
                    if (activity.isStopping()) {
                        return;
                    }
                    Date date = signBook.getCreateDate();
                    if (signBook.getDeleteDate() != null) {
                        date = signBook.getDeleteDate();
                    }
                    LocalDateTime deleteDate = LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
                    LocalDateTime nowDate = LocalDateTime.ofInstant(new Date().toInstant(), ZoneId.systemDefault());
                    long nbDays = ChronoUnit.DAYS.between(deleteDate, nowDate);
                    if (Math.abs(nbDays) >= globalProperties.getTrashKeepDelay()) {
                        signBookService.deleteDefinitive(signBook.getId(), userEppn);
                        i++;
                    }
                    lastProcessedId = signBook.getId();
                }
            } while (signBooks.size() == CLEAN_BATCH_SIZE);
            logger.info(i + " deleted item are cleaned");
        } else {
            logger.debug("cleaning trashes was skipped because neg value");
        }
    }


    @Async
    public void initArchive() {
        TaskActivity activity = activities.get(Task.archive);
        activity.run(() -> {
            logger.debug("scan all signRequest to archive");
            List<Long> signBookIds = signBookRepository.findIdToArchive();
            for (Long signBookId : signBookIds) {
                if (activity.isStopping()) {
                    return;
                }
                try {
                    if (!signBookService.needToBeExported(signBookId)) {
                        signBookService.archiveSignRequests(signBookId, "scheduler");
                    }
                } catch (EsupSignatureRuntimeException e) {
                    activity.markFailed();
                    logger.error(e.getMessage());
                }
            }
        });
    }

    @Async
    public void initCleanUploadingSignBooks() {
        activities.get(Task.cleanUploadingSignBooks).run(signBookService::cleanUploadingSignBooks);
    }

    @Async
    public void initDssRefresh() {
        if (isAvailable(Task.dssRefresh)) {
            TaskActivity activity = activities.get(Task.dssRefresh);
            activity.run(() -> {
                try {
                    dssService.refreshOj();
                } catch (Exception e) {
                    activity.markFailed();
                    logger.error("Error updating certificates", e);
                }
            });
        }
    }

    @Async
    public void initTrustedDomainsRefresh() {
        if (isAvailable(Task.trustedDomainsRefresh)) {
            TaskActivity activity = activities.get(Task.trustedDomainsRefresh);
            activity.run(() -> {
                if (!trustedDomainService.refresh()) {
                    activity.markFailed();
                }
            });
        } else {
            trustedDomainService.refresh();
        }
    }

    public void initAnonymizeUsers() {
        activities.get(Task.anonymizeUsers).run(() -> {
            List<Long> userIds = userService.getUserIdsToAnonymize();
            for (Long userId : userIds) {
                anonymizeService.anonymize(userId, false);
            }
        });
    }
}
