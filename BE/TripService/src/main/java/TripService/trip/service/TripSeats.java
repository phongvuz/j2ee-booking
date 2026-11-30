package TripService.trip.service;

import TripService.bus.entity.Bus;
import java.util.regex.Pattern;

public final class TripSeats {
    private static final Pattern BOOKING_CODE = Pattern.compile("([12])([ABC])([1-9][0-9]?)");

    private TripSeats() {}

    /** The booking code includes the floor, e.g. 1A1 or 2A5 on a 22-seat bus. */
    public static boolean contains(Bus bus, String seat) {
        var match = BOOKING_CODE.matcher(seat);
        if (!"ABC_ROW_V1".equals(bus.getSeatLayoutVersion()) || !match.matches()) return false;
        int number = Integer.parseInt(match.group(3));
        int index = (number - 1) * 3 + (match.group(2).charAt(0) - 'A');
        long rows = (bus.getSeatCount() + 2L) / 3;
        int floor = number <= (rows + 1) / 2 ? 1 : 2;
        return index < bus.getSeatCount() && floor == Integer.parseInt(match.group(1));
    }
}
