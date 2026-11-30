import PaymentHistory from "@/components/admin/payments/PaymentHistory";

export const metadata = { title: "Thanh toán online | Quản trị" };

export default function PaymentsPage() {
  return <PaymentHistory params={{}} ledger={[]} ledgerCount={0} ledgerPage={1} ledgerPages={1}
    payments={[]} count={0} page={1} pages={1} />;
}
