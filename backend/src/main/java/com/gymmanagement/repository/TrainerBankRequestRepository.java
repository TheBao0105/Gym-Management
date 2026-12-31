package com.gymmanagement.repository;

import com.gymmanagement.entity.TrainerBankRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TrainerBankRequestRepository extends JpaRepository<TrainerBankRequest, Long> {
    Optional<TrainerBankRequest> findByTrainerIdAndCurrentTrue(Long trainerId);
}
