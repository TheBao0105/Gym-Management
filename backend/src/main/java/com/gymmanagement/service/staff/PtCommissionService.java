package com.gymmanagement.service.staff;

import com.gymmanagement.entity.training.Booking;
import com.gymmanagement.enums.training.BookingStatus;
import com.gymmanagement.exception.ConflictException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

@Service
public class PtCommissionService {

    // Only pre-upgrade reservations may have an existing commission. Never price them at today's rate.
    void settleLegacy(Booking booking, BookingStatus outcome) {
        if (booking.getPtCommission() == null || booking.getPtRate() == null
                || booking.getPtNoShowRate() == null) {
            throw new ConflictException("Buổi PT cũ thiếu đơn giá đã lưu, cần đối chiếu trước khi chốt");
        }
        if (outcome == BookingStatus.NO_SHOW) {
            int attendance = booking.getPtNoShowRate();
            var base = sessionBase(booking);
            if (booking.getPtBase() == null || booking.getPtBase() != base.setScale(0, RoundingMode.HALF_UP).longValueExact()) {
                throw new ConflictException("Giá trị buổi PT cũ đã thay đổi, cần đối chiếu trước khi chốt");
            }
            booking.setPtAttendanceRate(attendance);
            booking.setPtCommission(base
                    .multiply(BigDecimal.valueOf((long) booking.getPtRate() * attendance))
                    .movePointLeft(4).setScale(0, RoundingMode.HALF_UP).longValueExact());
        }
    }

    private BigDecimal sessionBase(Booking booking) {
        var pass = booking.getPtMembership();
        if (pass.getPtSessionsIncluded() <= 0 || (!pass.isPtOnly() && booking.getPtHourlyRate() == null)) {
            throw new ConflictException("Thiếu dữ liệu đối chiếu buổi PT cũ");
        }
        if (pass.isPtOnly()) {
            return pass.getPriceAtPurchase().divide(BigDecimal.valueOf(pass.getPtSessionsIncluded()), 8, RoundingMode.HALF_UP);
        }
        var slot = booking.getSchedule();
        long seconds = Duration.between(slot.getStartTime(), slot.getEndTime()).getSeconds();
        return booking.getPtHourlyRate().multiply(BigDecimal.valueOf(seconds))
                .divide(BigDecimal.valueOf(3600), 8, RoundingMode.HALF_UP);
    }
}
