import { notFound } from "next/navigation";
import ErrorScreen from "@/components/ErrorScreen";
import TripDetailView from "@/components/trips/TripDetailView";
import { ApiError } from "@/lib/api-client";
import { publicTripCard, type PublicTrip, type SeatState } from "@/lib/booking-api";
import { BusinessError } from "@/lib/business-error";
import { spring, springPageError } from "@/lib/spring";
import { parseTripId } from "@/lib/trip-id";

export default async function TripDetailPage({ params }: PageProps<"/trips/[id]">) {
  let id: number;
  const { id: tripId } = await params;
  try { id = parseTripId(tripId); }
  catch (error) {
    if (!(error instanceof BusinessError)) throw error;
    return <ErrorScreen title="Mã chuyến xe không hợp lệ" message={error.message} />;
  }
  const result = await Promise.all([
    spring<PublicTrip>("trip", `/api/public/trips/${id}`).catch((error) => {
      if (error instanceof ApiError && error.status === 404) notFound();
      throw error;
    }),
    spring<SeatState[]>("trip", `/api/public/trips/${id}/availability`),
  ]).catch(springPageError);
  if (typeof result === "string") return <ErrorScreen title="Không tải được thông tin chuyến xe và ghế" message={result} />;

  const [trip, seats] = result;
  const card = publicTripCard(trip);
  return <TripDetailView tripInfo={{ ...card, status: "OPEN", time: new Date(card.time) }}
    bookedSeats={seats.filter(({ booked }) => booked).map(({ seat }) => seat)} />;
}
