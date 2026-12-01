import { notFound } from "next/navigation";
import TripDetailView from "@/components/trips/TripDetailView";
import { ApiError } from "@/lib/api-client";
import { publicTripCard, type PublicTrip, type SeatState } from "@/lib/booking-api";
import { spring } from "@/lib/spring";
import { parseTripId } from "@/lib/trip-id";

export default async function TripDetailPage({ params }: PageProps<"/trips/[id]">) {
  let id: number;
  try { id = parseTripId((await params).id); }
  catch { notFound(); }
  const [trip, seats] = await Promise.all([
    spring<PublicTrip>("trip", `/api/public/trips/${id}`).catch((error) => {
      if (error instanceof ApiError && error.status === 404) notFound();
      throw error;
    }),
    spring<SeatState[]>("trip", `/api/public/trips/${id}/availability`),
  ]);
  const card = publicTripCard(trip);
  return <TripDetailView tripInfo={{ ...card, status: "OPEN", time: new Date(card.time) }}
    bookedSeats={seats.filter(({ booked }) => booked).map(({ seat }) => seat)} />;
}
