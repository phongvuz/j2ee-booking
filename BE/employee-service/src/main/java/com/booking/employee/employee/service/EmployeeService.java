package com.booking.employee.employee.service;

import com.booking.employee.employee.dto.EmployeeRequest;
import com.booking.employee.employee.dto.EmployeeResponse;
import com.booking.employee.employee.mapper.EmployeeMapper;
import com.booking.employee.employee.entity.Employee;
import com.booking.employee.employee.entity.EmployeeStatus;
import com.booking.employee.employee.repository.EmployeeRepository;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employees;
    private final EmployeeMapper mapper;

    public List<EmployeeResponse> list() {
        return employees.findAll().stream().map(mapper::toResponse).toList();
    }

    public EmployeeResponse get(Long id) {
        return mapper.toResponse(find(id));
    }

    public record EmployeePage(List<EmployeeResponse> content, int page, int size, long totalElements, int totalPages) {}

    public EmployeePage search(EmployeeStatus status, String role, String department, String search, int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Phân trang không hợp lệ.");
        var result = employees.search(status, role.strip(), department.strip(), search.strip(), org.springframework.data.domain.PageRequest.of(
                page, size, org.springframework.data.domain.Sort.by("id")));
        return new EmployeePage(result.map(mapper::toResponse).getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    public List<String> onLeaveNames() {
        return employees.findTop3ByStatusOrderById(EmployeeStatus.ON_LEAVE).stream().map(Employee::getName).toList();
    }

    private Employee find(Long id) { return employees.findById(id).orElseThrow(EmployeeService::notFound); }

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
        var employee = find(id);
        String role = employee.getRole().strip();
        return employee.getStatus() == EmployeeStatus.WORKING
                && driverRole(role);
    }

    public EmployeeResponse create(EmployeeRequest request) {
        request.validate();
        var employee = new Employee(request.msnv(), request.name(), request.role(), request.phone());
        if (request.status() == EmployeeStatus.RESIGNED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tạo nhân viên đã nghỉ việc.");
        }
        if (request.status() != null) employee.updateWorkStatus(request.status());
        applyDetails(employee, request);
        return mapper.toResponse(save(employee));
    }

    @Transactional
    public EmployeeResponse update(Long id, EmployeeRequest request) {
        request.validate();
        Employee employee = findForUpdate(id);
        EmployeeStatus status = request.status();
        if (!driverRole(request.role()) || status == EmployeeStatus.ON_LEAVE || status == EmployeeStatus.RESIGNED) requireUnassigned(id);
        if (status != null && status != employee.getStatus()) {
            if (employee.getStatus() == EmployeeStatus.RESIGNED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Nhân viên đã nghỉ việc.");
            }
            if (status == EmployeeStatus.RESIGNED) employee.resign();
            else employee.updateWorkStatus(status);
        }
        applyDetails(employee, request);
        employee.updateProfile(request.msnv(), request.name(), request.role(), request.phone());
        return mapper.toResponse(save(employee));
    }

    @Transactional
    public void resign(Long id) {
        var employee = findForUpdate(id);
        requireUnassigned(id);
        employee.resign();
    }

    @Transactional
    public EmployeeResponse updateWorkStatus(Long id, EmployeeStatus status) {
        if (status != EmployeeStatus.WORKING && status != EmployeeStatus.ON_LEAVE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Trạng thái phải là WORKING hoặc ON_LEAVE.");
        }
        Employee employee = findForUpdate(id);
        if (employee.getStatus() == EmployeeStatus.RESIGNED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nhân viên đã nghỉ việc.");
        }
        if (status == EmployeeStatus.ON_LEAVE) requireUnassigned(id);
        employee.updateWorkStatus(status);
        return mapper.toResponse(employee);
    }


    private boolean driverRole(String role) {
        return "Driver".equalsIgnoreCase(role) || "Tài xế".equalsIgnoreCase(role);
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
