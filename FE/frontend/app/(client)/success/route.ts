import { requestBookingPayment } from "@/lib/vnpay-server";

export async function GET(request: Request) {
  const fields = new URLSearchParams(
    [...new URL(request.url).searchParams].filter(([name]) => name.startsWith("vnp_")),
  );
  const query = fields.toString();
  const hasCallback = fields.has("vnp_SecureHash") && query.length < 8192;
  let registrationFailed = false;

  if (hasCallback && fields.get("vnp_ResponseCode") === "00" && fields.get("vnp_TransactionStatus") === "00") {
    try {
      const response = await requestBookingPayment("/return", { method: "POST", body: fields });
      registrationFailed = !response.ok;
    } catch {
      registrationFailed = true;
    }
  }

  return new Response(null, {
    status: 303,
    headers: {
      Location: hasCallback ? `/success/result?${query}${registrationFailed ? "&callbackError=not_recorded" : ""}`
        : `/success/result${query.length >= 8192 ? "?callbackError=too_long" : ""}`,
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
    },
  });
}
