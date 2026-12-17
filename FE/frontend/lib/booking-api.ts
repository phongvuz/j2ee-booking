import { buildQuery } from "@/lib/api-client";
import type { PublicTripFilters } from "@/lib/public-trip-search";
import { spring, type SpringPage } from "@/lib/spring";
import { locationSearchValues, resolveLocationName } from "@/lib/trip-display";

export type PublicTrip = {
  tripId: number; tripCode: string; departure: string; destination: string;
  departsAt: string; priceVnd: number; availableSeats: number;
  bus: { busId: number; type: string; seatCount: number };
};
export type SeatState = { seat: string; booked: boolean; mine: boolean };
export type SpringOrder = {
  id: number; pnrCode: string; customerName: string; customerPhone: string; userId: number | null;
  tripId: number; departure: string; destination: string; departureDate: string; departureTime: string;
  seats: string[]; totalPrice: number; refundDue: number; status: "PENDING" | "PAID" | "CANCELLED";
  expiresAt: string; bookingDate: string;
  tickets: { id: number; seatCode: string; unitPrice: number; status: SpringOrder["status"];
    paymentMethod: string | null; cancellations: { id: number; refundDue: boolean; refundAmountVnd: number; refundedAt: string | null }[] }[];
};

export function publicTrips(filters: Partial<PublicTripFilters> = {}, size = 20) {
  const query = new URLSearchParams(buildQuery({
    from: filters.from, date: filters.date, times: filters.times?.join(","),
    vehicles: filters.vehicles?.join(","), page: (filters.page ?? 1) - 1, size,
  }));
  if (filters.to) {
    for (const value of locationSearchValues(filters.to)) query.append("to", value);
  }
  return spring<SpringPage<PublicTrip>>("trip", `/api/public/trips?${query}`);
}

export function publicTripCard(trip: PublicTrip) {
  const busId = String(trip.bus.busId);
  return {
    id: trip.tripId, from: resolveLocationName(trip.departure), to: resolveLocationName(trip.destination),
    time: trip.departsAt, price: trip.priceVnd, availableSeats: trip.availableSeats,
    capacity: trip.bus.seatCount, busId, bus: { id: busId, plate: "", type: trip.bus.type, capacity: trip.bus.seatCount, status: "ACTIVE" },
  };
}

export function orderCard(order: SpringOrder) {
  return {
    id: order.id, pnr: order.pnrCode, seatNumber: order.seats.join(", "),
    status: order.status === "PAID" ? "CONFIRMED" : order.status,
    totalPrice: order.totalPrice, createdAt: new Date(`${order.bookingDate}+07:00`),
    user: { fullName: order.customerName, phone: order.customerPhone },
    trip: { id: order.tripId, from: resolveLocationName(order.departure), to: resolveLocationName(order.destination),
      time: new Date(`${order.departureDate}T${order.departureTime}+07:00`) },
  };
}
