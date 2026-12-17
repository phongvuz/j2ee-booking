package com.booking.employee.employee.service;

import com.booking.employee.employee.dto.EmployeeRequest;
import com.booking.employee.employee.dto.EmployeeResponse;
import com.booking.employee.employee.mapper.EmployeeMapper;
import com.booking.employee.employee.entity.Employee;
import com.booking.employee.employee.entity.EmployeeStatus;
import com.booking.employee.employee.repository.EmployeeRepository;
import com.booking.internal.ServiceHttp;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class EmployeeService {

    private final EmployeeRepository employees;
    private final EmployeeMapper mapper;
    private final JdbcClient db;
    private final ServiceHttp http;

    @Value("${TRIP_INTERNAL_URL:http://localhost:8080}")
    private String tripsUrl;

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
        boolean guarded = db.sql("SELECT EXISTS (SELECT 1 FROM driver_guards WHERE employee_id = ?)")
                .param(id).query(Boolean.class).single();
        if (guarded || http.request(HttpMethod.GET, tripsUrl + "/internal/drivers/" + id + "/assigned", null, Boolean.class)) {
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

    public record Driver(long id, String msnv, String name, EmployeeStatus status) {}

    public List<Driver> drivers() {
        return db.sql("""
                SELECT id, emp_code, name, status FROM employees
                WHERE lower(trim(role)) IN ('driver','tài xế') ORDER BY name, id
                """).query((row, index) -> new Driver(row.getLong("id"), row.getString("emp_code"),
                        row.getString("name"), EmployeeStatus.valueOf(row.getString("status")))).list();
    }

    @Transactional
    public void acquireDriver(long id, UUID token) {
        Employee employee = findForUpdate(id);
        if (employee.getStatus() != EmployeeStatus.WORKING || !driverRole(employee.getRole().strip())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tài xế không đủ điều kiện lái.");
        }
        int matched = db.sql("""
                INSERT INTO driver_guards(employee_id, token) VALUES (?, ?)
                ON CONFLICT (employee_id) DO UPDATE SET token = excluded.token
                WHERE driver_guards.token = excluded.token
                """).params(id, token).update();
        if (matched == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Tài xế đang được phân công.");
    }

    @Transactional
    public void releaseDriver(long id, UUID token) {
        db.sql("DELETE FROM driver_guards WHERE employee_id = ? AND token = ?").params(id, token).update();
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
                String constraint = exception.getCause() instanceof ConstraintViolationException violation
                        ? violation.getConstraintName() : null;
                String message = switch (constraint) {
                    case "employees_emp_code_key" -> "Mã nhân viên đã tồn tại.";
                    case "employees_email_unique" -> "Email đã được dùng cho nhân viên khác.";
                    case "employees_phone_key" -> "Số điện thoại đã được dùng cho nhân viên khác.";
                    case null, default -> "Mã nhân viên, email hoặc số điện thoại đã tồn tại.";
                };
                throw new ResponseStatusException(HttpStatus.CONFLICT, message, exception);
            }
            throw exception;
        }
    }

    public record Headcount(long current, long working, long onLeave, long resigned, long total, long drivers) {
    }
}
