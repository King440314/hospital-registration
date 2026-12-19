package com.hospital.admin.reconcile.job;

import com.hospital.admin.reconcile.service.ReconcileService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时对账 Job：默认每 60s 一轮，启动后延迟 30s；
 * 两轮确认逻辑在 ReconcileService 内（confirm-times=2）。
 */
@Component
public class ReconcileJob {

    private final ReconcileService reconcileService;
    private final boolean enabled;

    public ReconcileJob(ReconcileService reconcileService,
                        @Value("${hospital.reconcile.enabled:true}") boolean enabled) {
        this.reconcileService = reconcileService;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${hospital.reconcile.interval-ms:60000}",
            initialDelayString = "${hospital.reconcile.initial-delay-ms:30000}")
    public void run() {
        if (!enabled) {
            return;
        }
        reconcileService.runScheduledRound();
    }
}
