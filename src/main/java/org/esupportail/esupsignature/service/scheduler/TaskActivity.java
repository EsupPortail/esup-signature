package org.esupportail.esupsignature.service.scheduler;

import java.time.Duration;
import java.time.ZonedDateTime;

public class TaskActivity {

    public enum Status {
        waiting, running, stopping, completed, failed, stopped
    }

    private Status status = Status.waiting;
    private ZonedDateTime startedAt;
    private ZonedDateTime finishedAt;
    private boolean failed;

    public synchronized boolean start() {
        if (status == Status.running || status == Status.stopping) {
            return false;
        }
        startedAt = ZonedDateTime.now();
        finishedAt = null;
        failed = false;
        status = Status.running;
        return true;
    }

    public synchronized boolean requestStop() {
        if (status != Status.running) {
            return false;
        }
        status = Status.stopping;
        return true;
    }

    public synchronized boolean isStopping() {
        return status == Status.stopping;
    }

    public synchronized void markFailed() {
        failed = true;
    }

    public synchronized void finish() {
        finishedAt = ZonedDateTime.now();
        if (failed) {
            status = Status.failed;
        } else if (status == Status.stopping) {
            status = Status.stopped;
        } else {
            status = Status.completed;
        }
    }

    public void run(Runnable action) {
        if (!start()) {
            return;
        }
        try {
            action.run();
        } catch (RuntimeException | Error e) {
            markFailed();
            throw e;
        } finally {
            finish();
        }
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(status, startedAt, finishedAt);
    }

    public static class Snapshot {
        private final Status status;
        private final ZonedDateTime startedAt;
        private final ZonedDateTime finishedAt;

        private Snapshot(Status status, ZonedDateTime startedAt, ZonedDateTime finishedAt) {
            this.status = status;
            this.startedAt = startedAt;
            this.finishedAt = finishedAt;
        }

        public Status getStatus() {
            return status;
        }

        public ZonedDateTime getStartedAt() {
            return startedAt;
        }

        public ZonedDateTime getFinishedAt() {
            return finishedAt;
        }

        public Long getDurationMillis() {
            if (finishedAt == null) {
                return null;
            }
            return Duration.between(startedAt, finishedAt).toMillis();
        }
    }
}
