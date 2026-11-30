package com.booking.employee.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "employees")
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "emp_code", nullable = false, unique = true, length = 20)
    private String msnv;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 50)
    private String role;

    @Column(nullable = false, unique = true, length = 20)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private EmployeeStatus status = EmployeeStatus.WORKING;

    @Column(length = 254)
    private String email;
    @Column(length = 100)
    private String department;
    @Column(columnDefinition = "text")
    private String avatar;
    @Column(name = "identity_card", length = 40)
    private String identityCard;
    @Column(length = 300)
    private String address;
    @Column(name = "start_date")
    private java.time.LocalDate startDate;
    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.Instant createdAt = java.time.Instant.now();

    public void updateDetails(String email, String department, String avatar, String identityCard, String address,
            java.time.LocalDate startDate) {
        if (email != null) this.email = email.isBlank() ? null : email.strip();
        if (department != null) this.department = department.strip();
        if (avatar != null) this.avatar = avatar;
        if (identityCard != null) this.identityCard = identityCard.strip();
        if (address != null) this.address = address.strip();
        if (startDate != null) this.startDate = startDate;
    }

    public String getEmail() { return email; }
    public String getDepartment() { return department; }
    public String getAvatar() { return avatar; }
    public String getIdentityCard() { return identityCard; }
    public String getAddress() { return address; }
    public java.time.LocalDate getStartDate() { return startDate; }
    public java.time.Instant getCreatedAt() { return createdAt; }

    protected Employee() {
    }

    public Employee(String msnv, String name, String role, String phone) {
        updateProfile(msnv, name, role, phone);
    }

    public void updateProfile(String msnv, String name, String role, String phone) {
        this.msnv = msnv;
        this.name = name;
        this.role = role;
        this.phone = phone;
    }

    public void resign() {
        status = EmployeeStatus.RESIGNED;
    }

    public void updateWorkStatus(EmployeeStatus status) {
        this.status = status;
    }

    public Long getId() {
        return id;
    }

    public String getMsnv() {
        return msnv;
    }

    public String getName() {
        return name;
    }

    public String getRole() {
        return role;
    }

    public String getPhone() {
        return phone;
    }

    public EmployeeStatus getStatus() {
        return status;
    }
}
