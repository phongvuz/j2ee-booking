package com.nhom.booking.payment.repository;

import com.nhom.booking.payment.entity.VnpayAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VnpayAttemptRepository extends JpaRepository<VnpayAttempt, String> {
}
