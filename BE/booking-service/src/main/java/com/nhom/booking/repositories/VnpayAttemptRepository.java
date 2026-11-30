package com.nhom.booking.repositories;

import com.nhom.booking.entities.VnpayAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VnpayAttemptRepository extends JpaRepository<VnpayAttempt, String> {
}
