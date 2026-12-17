package com.booking.employee.employee.controller;

import com.booking.employee.common.dto.ApiResponse;
import com.booking.employee.employee.dto.EmployeeRequest;
import com.booking.employee.employee.dto.EmployeeResponse;
import com.booking.employee.employee.entity.EmployeeStatus;
import com.booking.employee.employee.service.EmployeeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;



@RestController
@RequestMapping("/employees")
public class EmployeeController {

    private final EmployeeService employees;

    public EmployeeController(EmployeeService employees) {
        this.employees = employees;
    }

    @GetMapping
    public ApiResponse<List<EmployeeResponse>> list() {
        return new ApiResponse<>(employees.list());
    }

    @GetMapping("/{id}")
    public ApiResponse<EmployeeResponse> get(@PathVariable Long id) {
        return new ApiResponse<>(employees.get(id));
    }

    @GetMapping("/search")
    public EmployeeService.EmployeePage search(
            @RequestParam(required = false) EmployeeStatus status,
            @RequestParam(defaultValue = "") String role,
            @RequestParam(defaultValue = "") String department,
            @RequestParam(defaultValue = "") String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return employees.search(status, role, department, search, page, size);
    }

    @GetMapping("/stats")
    public EmployeeService.Headcount stats() { return employees.headcount(); }

    @GetMapping("/{id}/driver-eligibility")
    public ApiResponse<DriverEligibility> driverEligibility(@PathVariable Long id) {
        return new ApiResponse<>(new DriverEligibility(employees.isDriverEligible(id)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<EmployeeResponse>> create(@Valid @RequestBody EmployeeRequest request) {
        var employee = employees.create(request);
        var location = ServletUriComponentsBuilder.fromCurrentRequestUri().path("/{id}").build(employee.id());
        return ResponseEntity.created(location).body(new ApiResponse<>(employee));
    }

    @PutMapping("/{id}")
    public ApiResponse<EmployeeResponse> update(@PathVariable Long id, @Valid @RequestBody EmployeeRequest request) {
        return new ApiResponse<>(employees.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<EmployeeResponse> updateWorkStatus(@PathVariable Long id, @Valid @RequestBody WorkStatusRequest request) {
        return new ApiResponse<>(employees.updateWorkStatus(id, EmployeeStatus.valueOf(request.status())));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resign(@PathVariable Long id) {
        employees.resign(id);
    }

    public record DriverEligibility(boolean eligible) {
    }

    public record WorkStatusRequest(
            @NotNull(message = "phải là WORKING hoặc ON_LEAVE.")
            @Pattern(regexp = "WORKING|ON_LEAVE", message = "phải là WORKING hoặc ON_LEAVE.") String status) {
    }
}
