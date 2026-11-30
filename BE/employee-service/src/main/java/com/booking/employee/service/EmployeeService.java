package com.booking.employee.service;

import com.booking.employee.dto.EmployeeRequest;
import com.booking.employee.model.Employee;
import com.booking.employee.model.EmployeeStatus;
import com.booking.employee.repository.EmployeeRepository;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmployeeService {

    private final EmployeeRepository employees;

    public EmployeeService(EmployeeRepository employees) {
        this.employees = employees;
    }

    public List<Employee> list() {
        return employees.findAll();
    }

    public record EmployeePage(List<Employee> content, int page, int size, long totalElements, int totalPages) {}

    public EmployeePage search(EmployeeStatus status, String role, String department, String search, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phân trang không hợp lệ.");
        var result = employees.search(status, role.strip(), department.strip(), search.strip(), org.springframework.data.domain.PageRequest.of(
                page, size, org.springframework.data.domain.Sort.by("id")));
        return new EmployeePage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    public List<String> onLeaveNames() {
        return employees.findTop3ByStatusOrderById(EmployeeStatus.ON_LEAVE).stream().map(Employee::getName).toList();
    }

    public Employee get(Long id) { return employees.findById(id).orElseThrow(EmployeeService::notFound); }

    public Headcount headcount() {
        var totals = new EnumMap<EmployeeStatus, Long>(EmployeeStatus.class);
        employees.countByWorkStatus().forEach(row -> totals.put(row.getStatus(), row.getTotal()));
        long working = totals.getOrDefault(EmployeeStatus.WORKING, 0L);
        long onLeave = totals.getOrDefault(EmployeeStatus.ON_LEAVE, 0L);
        long resigned = totals.getOrDefault(EmployeeStatus.RESIGNED, 0L);
        return new Headcount(working + onLeave, working, onLeave, resigned, working + onLeave + resigned,
                employees.countCurrentDrivers());
    }

    public boolean isDriverEligible(Long id) {
        var employee = employees.findById(id).orElseThrow(EmployeeService::notFound);
        String role = employee.getRole().strip();
        return employee.getStatus() == EmployeeStatus.WORKING
                && driverRole(role);
    }

    public Employee create(EmployeeRequest request) {
        request.validate();
        var employee = new Employee(request.msnv(), request.name(), request.role(), request.phone());
        applyDetails(employee, request);
        return save(employee);
    }

    @Transactional
    public Employee update(Long id, EmployeeRequest request) {
        request.validate();
        Employee employee = findForUpdate(id);
        if (!driverRole(request.role())) requireUnassigned(id);
        applyDetails(employee, request);
        employee.updateProfile(request.msnv(), request.name(), request.role(), request.phone());
        return save(employee);
    }

    @Transactional
    public void resign(Long id) {
        var employee = findForUpdate(id);
        requireUnassigned(id);
        employee.resign();
    }

    @Transactional
    public Employee updateWorkStatus(Long id, String status) {
        if (!"WORKING".equals(status) && !"ON_LEAVE".equals(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái phải là WORKING hoặc ON_LEAVE.");
        }
        Employee employee = findForUpdate(id);
        if (employee.getStatus() == EmployeeStatus.RESIGNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nhân viên đã nghỉ việc.");
        }
        if ("ON_LEAVE".equals(status)) requireUnassigned(id);
        employee.updateWorkStatus(EmployeeStatus.valueOf(status));
        return employee;
    }

    private boolean driverRole(String role) {
        return role.strip().equalsIgnoreCase("Tài xế") || role.strip().equalsIgnoreCase("Driver");
    }

    private void requireUnassigned(long id) {
        if (employees.hasScheduledTrips(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tài xế đang phụ trách chuyến mở bán hoặc đang chạy.");
        }
    }

    private void applyDetails(Employee employee, EmployeeRequest request) {
        employee.updateDetails(request.email(), request.department(), request.avatar(), request.identityCard(),
                request.address(), request.startDate());
    }

    private Employee findForUpdate(Long id) {
        return employees.findOneById(id).orElseThrow(EmployeeService::notFound);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nhân viên.");
    }

    private Employee save(Employee employee) {
        try {
            return employees.saveAndFlush(employee);
        } catch (DataIntegrityViolationException exception) {
            if (exception.getMostSpecificCause() instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Mã nhân viên, email hoặc số điện thoại đã tồn tại.", exception);
            }
            throw exception;
        }
    }

    public record Headcount(long current, long working, long onLeave, long resigned, long total, long drivers) {
    }
}
