package com.gymmanagement.scheduler;

import com.gymmanagement.service.membership.MembershipService;
import com.gymmanagement.service.training.ActivityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class MembershipExpiryScheduler {

    private final MembershipService membershipService;
    private final ActivityService activity;

    @EventListener(ApplicationReadyEvent.class)
    public void expireOverdueMembershipsOnStartup() {
        try {
            int updated = membershipService.expireOverdueMemberships();
            if (updated > 0) {
                log.info("Startup catch-up expired {} overdue memberships", updated);
            }
        } catch (Exception ex) {
            log.error("Failed to expire overdue memberships on application startup", ex);
        }
    }

    @Scheduled(fixedDelay = 60000)
    public void expirePendingOrders() {
        if (membershipService.expirePendingOrders() > 0) activity.changed();
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "${app.timezone:Asia/Ho_Chi_Minh}")
    public void expireOverdueMemberships() {
        try {
            int updated = membershipService.expireOverdueMemberships();
            if (updated > 0) {
                activity.changed();
                log.info("Expired {} overdue memberships", updated);
            }
        } catch (Exception ex) {
            log.error("Failed to expire overdue memberships in scheduled job", ex);
        }
    }
}
