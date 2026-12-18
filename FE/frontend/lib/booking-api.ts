import { buildQuery } from "@/lib/api-client";
import type { PublicTripFilters } from "@/lib/public-trip-search";
import { spring, type SpringPage } from "@/lib/spring";
import { locationSearchValues, resolveLocationName } from "@/lib/trip-display";
import type { BookingStatus } from "@/types/order";

export type PublicTrip = {
  tripId: number; tripCode: string; departure: string; destination: string;
  departsAt: string; priceVnd: number; availableSeats: number;
  bus: { busId: number; type: string; seatCount: number };
};
export type SeatState = { seat: string; booked: boolean; mine: boolean };
export type SpringOrder = {
  id: number; pnrCode: string; customerName: string; customerPhone: string; userId: number | null;
  tripId: number; tripCode?: string; departure: string; destination: string; departureDate: string; departureTime: string;
  seats: string[]; totalPrice: number; refundDue: number; status: "PENDING" | "PAID" | "CANCELLED";
  expiresAt: string; bookingDate: string;
  tickets: { id: number; seatCode: string; unitPrice: number; status: SpringOrder["status"];
    paymentMethod: string | null; cancellations: { id: number; refundDue: boolean; refundAmountVnd: number; refundedAt: string | null }[] }[];
};
type PublicOrderDetails = Pick<SpringOrder, "tripId" | "tripCode" | "departure" | "destination" | "departureDate"
  | "departureTime" | "bookingDate" | "seats" | "totalPrice" | "refundDue"> & {
  tickets: Pick<SpringOrder["tickets"][number], "seatCode" | "status" | "unitPrice" | "paymentMethod">[];
};
export type SpringOrderLookup = {
  pnrCode: string;
  status: SpringOrder["status"];
  details: SpringOrder | null;
  publicDetails?: PublicOrderDetails | null;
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
    status: bookingStatus(order.status),
    totalPrice: order.totalPrice, createdAt: new Date(`${order.bookingDate}+07:00`),
    user: { fullName: order.customerName, phone: order.customerPhone },
    trip: orderTrip(order),
  };
}

function orderTrip(order: Pick<PublicOrderDetails, "tripId" | "departure" | "destination" | "departureDate" | "departureTime">) {
  return { id: order.tripId, from: resolveLocationName(order.departure), to: resolveLocationName(order.destination),
    time: new Date(`${order.departureDate}T${order.departureTime}+07:00`) };
}

export function lookupOrderCard(order: SpringOrderLookup, details: PublicOrderDetails) {
  const trip = orderTrip(details);
  return {
    pnr: order.pnrCode, status: bookingStatus(order.status), seatNumber: details.seats.join(", "),
    totalPrice: details.totalPrice, refundDue: details.refundDue, createdAt: new Date(`${details.bookingDate}+07:00`).toJSON(),
    user: order.details ? { fullName: order.details.customerName, phone: order.details.customerPhone } : null,
    trip: { ...trip, code: details.tripCode, time: trip.time.toJSON() },
    tickets: details.tickets.map(({ seatCode, status, unitPrice, paymentMethod }) => ({
      seatCode, status: bookingStatus(status), unitPrice, paymentMethod,
    })),
  };
}

export function bookingStatus(status: SpringOrder["status"]): BookingStatus {
  return status === "PAID" ? "CONFIRMED" : status;
}

export type OrderLookupResult = { pnr: string; status: BookingStatus } | ReturnType<typeof lookupOrderCard>;
