package com.booking.employee.service;

import com.booking.employee.dto.EmployeeRequest;
import com.booking.employee.dto.EmployeeResponse;
import com.booking.employee.mapper.EmployeeMapper;
import com.booking.employee.model.Employee;
import com.booking.employee.model.EmployeeStatus;
import com.booking.employee.repository.EmployeeRepository;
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

    public Headcount headcount() {
        var totals = new EnumMap<EmployeeStatus, Long>(EmployeeStatus.class);
        employees.countByWorkStatus().forEach(row -> totals.put(row.getStatus(), row.getTotal()));
        long working = totals.getOrDefault(EmployeeStatus.WORKING, 0L);
        long onLeave = totals.getOrDefault(EmployeeStatus.ON_LEAVE, 0L);
        return new Headcount(working + onLeave, working, onLeave, totals.getOrDefault(EmployeeStatus.RESIGNED, 0L));
    }

    public boolean isDriverEligible(Long id) {
        var employee = find(id);
        String role = employee.getRole().strip();
        return employee.getStatus() == EmployeeStatus.WORKING
                && (role.equalsIgnoreCase("Tài xế") || role.equalsIgnoreCase("Driver"));
    }

    public EmployeeResponse create(EmployeeRequest request) {
        return mapper.toResponse(save(mapper.toEntity(request)));
    }

    @Transactional
    public EmployeeResponse update(Long id, EmployeeRequest request) {
        Employee employee = findForUpdate(id);
        employee.updateProfile(request.msnv(), request.name(), request.role(), request.phone());
        return mapper.toResponse(save(employee));
    }

    @Transactional
    public void resign(Long id) {
        findForUpdate(id).resign();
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
        employee.updateWorkStatus(status);
        return mapper.toResponse(employee);
    }

    private Employee find(Long id) {
        return employees.findById(id).orElseThrow(EmployeeService::notFound);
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
                        "Mã nhân viên hoặc số điện thoại đã tồn tại.", exception);
            }
            throw exception;
        }
    }

    public record Headcount(long current, long working, long onLeave, long resigned) {
    }
}
