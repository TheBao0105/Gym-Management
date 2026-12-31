package com.gymmanagement.entity.staff;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "trainer_bank_requests")
@Getter
@Setter
public class TrainerBankRequest {
    public enum Status { PENDING, APPROVED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long trainerId;
    @Column(length = 6)
    private String bankBin;
    @Column(length = 19)
    private String bankAccount;
    @Column(length = 100)
    private String bankHolder;
    @Column(name = "is_current")
    private boolean current = true;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;
    private LocalDateTime submittedAt;
    private Long submittedBy;
    private LocalDateTime reviewedAt;
    private Long reviewedBy;
    @Column(length = 500)
    private String rejectionReason;
}
