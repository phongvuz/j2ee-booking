import { FiArrowRight } from "react-icons/fi";
import Link from "next/link";
import HomeHero from "@/components/home/HomeHero";
import SearchWidget from "@/components/home/SearchWidget";
import FeaturedDestinations from "@/components/home/FeaturedDestinations";
import TravelGuides from "@/components/home/TravelGuides";
import TravelRoadmap from "@/components/home/TravelRoadmap";
import RouteCard from "@/components/RouteCard";
import { publicTrips } from "@/lib/booking-api";
import { buildQuery } from "@/lib/api-client";
import { resolveLocationName } from "@/lib/trip-display";

const photos: Record<string, string> = { DLT: "dalat", HAN: "hanoi", NHA: "nhatrang", SGN: "beach" };

export default async function Home() {
  const trips = await publicTrips({}, 100).catch(() => null);
  const routes = new Map<string, NonNullable<typeof trips>["content"][number]>();
  for (const trip of trips?.content ?? []) {
    const key = JSON.stringify([trip.departure, trip.destination]);
    const current = routes.get(key);
    if (!current || trip.priceVnd < current.priceVnd) routes.set(key, trip);
  }
  const options = [...routes.values()].map((trip) => ({
    from: trip.departure, to: trip.destination, date: trip.departsAt.slice(0, 10),
  }));
  return <div className="flex flex-col bg-brand-bg">
    <HomeHero />
    <SearchWidget options={options} />
    <FeaturedDestinations />
    <TravelGuides />
    <section id="open-routes" className="border-t border-brand-light bg-white py-16">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="mb-8 flex flex-wrap items-end justify-between gap-3">
          <h2 className="font-serif text-3xl font-black tracking-tight">Các tuyến xe đang mở bán</h2>
          <Link href="/trips" className="inline-flex items-center gap-1 font-semibold text-brand-primary">
            Xem tất cả chuyến xe <FiArrowRight aria-hidden="true" />
          </Link>
        </div>
        <div className="grid gap-8 md:grid-cols-3">
          {[...routes.entries()].slice(0, 3).map(([key, trip]) => <RouteCard key={key}
            from={resolveLocationName(trip.departure)} to={resolveLocationName(trip.destination)}
            price={trip.priceVnd} imageUrl={`/images/${photos[trip.destination] ?? "beach"}.jpg`}
            href={`/trips?${buildQuery({ from: trip.departure, to: trip.destination })}`} />)}
          {routes.size === 0 && <p className="col-span-full rounded-xl border border-brand-border bg-brand-bg p-6">
            {trips ? "Hiện chưa có chuyến còn ghế đang mở bán." : "Chưa tải được lịch chuyến. Vui lòng thử lại sau."}
          </p>}
        </div>
      </div>
    </section>
    <TravelRoadmap />
  </div>;
}
