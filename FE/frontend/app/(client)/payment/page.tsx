import VnpayCheckoutForm from "@/components/payments/VnpayCheckoutForm";

export const metadata = { title: "Thanh toán VNPay | Nhà xe Sài Gòn" };

export default async function PaymentPage({ searchParams }: PageProps<"/payment">) {
  const { pnr } = await searchParams;
  return <div className="mx-auto w-full max-w-lg px-4 py-12">
    <section className="rounded-2xl border border-brand-border bg-white p-6">
      <h1 className="text-2xl font-bold">Thanh toán vé qua VNPay</h1>
      <p className="mt-2 text-sm text-slate-600">Nhập mã và số điện thoại của lượt đặt vé đang chờ thanh toán. Sandbox dùng thẻ thử, không trừ tiền thật.</p>
      <VnpayCheckoutForm defaults={{ pnr: typeof pnr === "string" ? pnr.slice(0, 30) : undefined }} />
    </section>
  </div>;
}
