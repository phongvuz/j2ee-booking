package com.booking.employee.mapper;

import com.booking.employee.dto.EmployeeRequest;
import com.booking.employee.dto.EmployeeResponse;
import com.booking.employee.model.Employee;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EmployeeMapper {
    Employee toEntity(EmployeeRequest request);

    EmployeeResponse toResponse(Employee employee);
}
