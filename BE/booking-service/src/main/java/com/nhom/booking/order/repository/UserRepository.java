package com.nhom.booking.order.repository;

import com.nhom.booking.order.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

/** TẠM THỜI - Người 4 (Auth) sẽ thay bằng bản đầy đủ. */
public interface UserRepository extends JpaRepository<User, Long> {
}
