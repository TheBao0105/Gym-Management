package com.gymmanagement.repository.staff;

import com.gymmanagement.entity.staff.TrainerBankRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TrainerBankRequestRepository extends JpaRepository<TrainerBankRequest, Long> {
    Optional<TrainerBankRequest> findByTrainerIdAndCurrentTrue(Long trainerId);
}
