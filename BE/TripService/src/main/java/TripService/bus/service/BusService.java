package TripService.bus.service;

import TripService.bus.dto.BusRequest;
import TripService.bus.dto.BusResponse;
import TripService.common.dto.PageResponse;
import TripService.bus.entity.BusStatus;
import java.util.List;

public interface BusService {

    BusResponse create(BusRequest request);
    BusResponse getById(Long id);
    PageResponse<BusResponse> getAll(BusStatus status, String type, String search, int page, int size);
    BusResponse changeStatus(Long id, BusStatus status);
    BusStats stats();

    record BusStats(long activeBuses, long maintenanceBuses, long inactiveBuses, long totalTrips,
                    List<String> maintenancePlates) {}
    BusResponse update(Long id, BusRequest request);
    void delete(Long id);
}
