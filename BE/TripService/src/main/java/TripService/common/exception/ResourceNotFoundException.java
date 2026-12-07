package TripService.common.exception;

public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String resource, Long id) {
        super("Không tìm thấy " + resource + " có mã " + id + ".");
    }
}
