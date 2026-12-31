package com.gymmanagement.scheduler;

import com.gymmanagement.service.training.ActivityService;
import com.gymmanagement.service.training.CheckInService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CheckInScheduler {
    private final CheckInService checkInService;
    private final ActivityService activity;

    // Leave time for staff to confirm classes that finish at closing time.
    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 0 0 * * *", zone = "${app.timezone:Asia/Ho_Chi_Minh}")
    public void closeMissedCheckouts() {
        if (checkInService.closeMissedCheckouts() > 0) activity.changed();
    }
}
