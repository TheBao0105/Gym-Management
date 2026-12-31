package com.gymmanagement.service.training;

import com.gymmanagement.entity.training.Schedule;
import com.gymmanagement.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class ActivityService {
    private final JdbcTemplate sql;
    private final Clock clock;
    private final Set<SseEmitter> listeners = ConcurrentHashMap.newKeySet();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public record Notice(long id, String message, LocalDateTime createdAt, boolean unread) {}
    public record Audit(long id, String actor, String action, LocalDateTime occurredAt) {}

    public void lesson(Schedule slot, String action, Long memberUserId) {
        String message = action + " · " + slot.getTitle() + " · " + slot.getStartTime().format(TIME);
        if (memberUserId != null) notifyUser(memberUserId, message);
        if (slot.getTrainer() != null && slot.getTrainer().getUserId() != null) {
            notifyUser(slot.getTrainer().getUserId(), message);
        }
    }

    public void notifyAdmins(Schedule lesson, String action, String bookingCode) {
        notifyAdmins(action + " · " + bookingCode + " · " + lesson.getTrainer().getFullName()
                + " · " + lesson.getTitle() + " · " + lesson.getStartTime().format(TIME));
    }

    public void notifyAdmins(String message) {
        sql.update("""
                INSERT INTO gym_notices(user_id,message)
                SELECT id, ? FROM users WHERE role='ADMIN' AND status='ACTIVE'
                """, message);
    }

    public void notifyUser(Long id, String message) {
        sql.update("INSERT INTO gym_notices(user_id,message) VALUES (?,?)", id, message);
    }

    // Both entry and notification run under the same schedule lock as booking.
    void waitForClass(long scheduleId, long memberId) {
        sql.update("""
                INSERT INTO class_waitlist(schedule_id,member_id)
                SELECT ?,? WHERE NOT EXISTS (
                    SELECT 1 FROM class_waitlist WHERE schedule_id=? AND member_id=?)
                """, scheduleId, memberId, scheduleId, memberId);
    }

    public List<Long> myWaitlist() {
        return sql.queryForList("""
                SELECT w.schedule_id FROM class_waitlist w JOIN members m ON m.id=w.member_id
                JOIN schedules s ON s.id=w.schedule_id
                WHERE m.user_id=? AND s.status='SCHEDULED' AND s.start_time>?
                """, Long.class, SecurityUtils.getCurrentUserId(), LocalDateTime.now(clock));
    }

    public void leaveWaitlist(long id) {
        sql.update("""
                DELETE w FROM class_waitlist w JOIN members m ON m.id=w.member_id
                WHERE w.schedule_id=? AND m.user_id=?
                """, id, SecurityUtils.getCurrentUserId());
    }

    void clearWaitlist(long id) {
        sql.update("DELETE FROM class_waitlist WHERE schedule_id=?", id);
    }

    void openClassSeat(Schedule slot) {
        String message = "Lớp " + slot.getTitle() + " · " + slot.getStartTime().format(TIME)
                + " đã có chỗ. Vào Đặt lịch để tự đặt, hệ thống không giữ chỗ.";
        sql.update("""
                INSERT INTO gym_notices(user_id,message)
                SELECT m.user_id,? FROM class_waitlist w JOIN members m ON m.id=w.member_id
                WHERE w.schedule_id=?
                """, message, slot.getId());
        clearWaitlist(slot.getId());
    }

    @Scheduled(initialDelay = 10000, fixedDelay = 60000)
    @Transactional
    public void remindBookings() {
        var now = LocalDateTime.now(clock);
        int sent = sql.update("""
                WITH due AS (
                    SELECT m.user_id, CONCAT(N'Nhắc lịch · ', b.booking_code, N' · ', s.title, N' · ',
                        CONVERT(varchar(10),s.start_time,103), ' ',CONVERT(varchar(5),s.start_time,108)) msg
                    FROM bookings b JOIN schedules s ON s.id=b.schedule_id JOIN members m ON m.id=b.member_id
                    WHERE b.status='BOOKED' AND s.status='SCHEDULED' AND s.start_time>? AND s.start_time<=?
                )
                INSERT INTO gym_notices(user_id,message)
                SELECT d.user_id,d.msg FROM due d WHERE NOT EXISTS (
                    SELECT 1 FROM gym_notices n WITH (UPDLOCK,HOLDLOCK)
                    WHERE n.user_id=d.user_id AND n.message=d.msg)
                """, now, now.plusMinutes(60));
        if (sent > 0) changed();
    }

    @Scheduled(initialDelay = 5000, fixedDelay = 60000)
    @Transactional
    public void closeClasses() {
        // End of the class is independent of the attendance decision for each member.
        int closed = sql.update("""
            UPDATE schedules SET status='COMPLETED',updated_at=SYSDATETIME()
            WHERE status='SCHEDULED' AND personal_training=0 AND end_time<=?
                """, LocalDateTime.now(clock));
        if (closed > 0) {
            sql.update("""
                    DELETE w FROM class_waitlist w JOIN schedules s ON s.id=w.schedule_id
                    WHERE s.status<>'SCHEDULED'
                    """);
            changed();
        }
    }

    @Scheduled(initialDelay = 15000, fixedDelay = 3600000)
    @Transactional
    public void remindExpiringPasses() {
        int inserted = sql.update("""
            INSERT INTO gym_notices(user_id,message)
            SELECT u.user_id, u.msg FROM (
              SELECT m.user_id, CONCAT(N'Gói ',p.package_name,N' #',p.id,N' hết hạn ngày ',
                     CONVERT(varchar(10),p.end_date,103)) msg
              FROM memberships p JOIN members m ON p.member_id=m.id WHERE p.status='ACTIVE'
              AND p.end_date BETWEEN CAST(GETDATE() AS date) AND DATEADD(day,7,CAST(GETDATE() AS date))
            ) u WHERE NOT EXISTS (SELECT 1 FROM gym_notices n WHERE n.user_id=u.user_id AND n.message=u.msg)
            """);
        if (inserted > 0) changed();
    }

    public List<Notice> inbox() {
        return sql.query("""
            SELECT TOP 50 id,message,created_at,read_at FROM gym_notices WHERE user_id=? ORDER BY id DESC
            """, (r,i) -> new Notice(r.getLong(1), r.getString(2), r.getTimestamp(3).toLocalDateTime(),
                r.getTimestamp(4) == null), SecurityUtils.getCurrentUserId());
    }

    public void read(long through) {
        sql.update("UPDATE gym_notices SET read_at=SYSDATETIME() WHERE user_id=? AND id<=? AND read_at IS NULL",
                SecurityUtils.getCurrentUserId(), through);
    }

    public void audit(long actor, String action) {
        sql.update("INSERT INTO gym_audit(actor_id,action) VALUES (?,?)", actor, action);
    }

    public List<Audit> history(long before) {
        return sql.query("""
            SELECT TOP 50 a.id,u.full_name,a.action,a.occurred_at FROM gym_audit a
            JOIN users u ON u.id=a.actor_id WHERE a.id<? ORDER BY a.id DESC
            """, (r,i) -> new Audit(r.getLong(1), r.getString(2), r.getString(3),
                r.getTimestamp(4).toLocalDateTime()), before);
    }

    // Send invalidation only. The client re-reads its own authorized resources.
    public SseEmitter events() {
        var emitter = new SseEmitter(55000L);
        emitter.onCompletion(() -> listeners.remove(emitter));
        emitter.onTimeout(() -> {
            listeners.remove(emitter);
            emitter.complete();
        });
        emitter.onError(error -> listeners.remove(emitter));
        listeners.add(emitter);
        try {
            emitter.send(SseEmitter.event().data("ready"));
        } catch (IOException | IllegalStateException error) {
            listeners.remove(emitter);
            emitter.completeWithError(error);
        }
        return emitter;
    }

    @Scheduled(fixedDelay = 5000)
    public void heartbeat() {
        broadcast(SseEmitter.event().comment("keepalive"));
    }

    public void changed() {
        // Scheduled jobs can run inside a transaction. Clients must only see committed changes.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() {
                    sendRefresh();
                }
            });
        } else {
            sendRefresh();
        }
    }

    private void sendRefresh() {
        broadcast(SseEmitter.event().data("refresh"));
    }

    private void broadcast(SseEmitter.SseEventBuilder event) {
        for (var listener : listeners) {
            try {
                listener.send(event);
            } catch (IOException | IllegalStateException disconnected) {
                listeners.remove(listener);
            }
        }
    }
}
