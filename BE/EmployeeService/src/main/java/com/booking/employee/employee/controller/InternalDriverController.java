package com.booking.employee.employee.controller;

import com.booking.employee.employee.service.EmployeeService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/drivers")
public class InternalDriverController {
    private final EmployeeService employees;

    public InternalDriverController(EmployeeService employees) {
        this.employees = employees;
    }

    @GetMapping
    public List<EmployeeService.Driver> drivers() {
        return employees.drivers();
    }

    @PutMapping("/{id}/guard/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acquire(@PathVariable long id, @PathVariable UUID token) {
        employees.acquireDriver(id, token);
    }

    @DeleteMapping("/{id}/guard/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable long id, @PathVariable UUID token) {
        employees.releaseDriver(id, token);
    }
}
