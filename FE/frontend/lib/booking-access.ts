import { createHash, timingSafeEqual } from "node:crypto";
import { cookies } from "next/headers";
import type { NextResponse } from "next/server";
import { prisma } from "@/lib/prisma";
import { bookingAccessSignature, getCurrentCustomer, sessionCookieOptions, SESSION_AGE } from "@/lib/session";

function cookieName(pnr: string) {
  return "booking_" + createHash("sha256").update(pnr).digest("hex");
}

export function grantBookingAccess(response: NextResponse, pnr: string) {
  const expiresAt = String(Date.now() + SESSION_AGE * 1000);
  const signature = bookingAccessSignature(pnr, expiresAt);
  response.cookies.set(cookieName(pnr), expiresAt + "." + signature, sessionCookieOptions);
}

export async function canAccessBooking(pnr: string) {
  const proof = (await cookies()).get(cookieName(pnr))?.value;
  if (proof && /^\d{13}\.[a-f0-9]{64}$/.test(proof)) {
    const [expiresAt, signature] = proof.split(".");
    if (Number(expiresAt) > Date.now() && timingSafeEqual(
      Buffer.from(signature, "hex"), Buffer.from(bookingAccessSignature(pnr, expiresAt), "hex"),
    )) return true;
  }
  const customer = await getCurrentCustomer();
  if (!customer) return false;
  return !!(await prisma.booking.findFirst({
    where: { pnr, userId: customer.userId },
    select: { id: true },
  }));
}
