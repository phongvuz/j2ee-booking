import Link from "next/link";
import GoogleLinkForm from "@/components/auth/GoogleLinkForm";
import { requireSession } from "@/lib/session";
import { spring } from "@/lib/spring";

import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không tải được hồ sơ tài khoản", async function ProfilePage() {
  const { user } = await requireSession("/profile");
  const providers = await spring<{ google: boolean }>("auth", "/api/auth/providers");
  return <div className="mx-auto max-w-2xl px-4 py-10">
    <section className="space-y-4 rounded-2xl border border-brand-border bg-white p-6">
      <h1 className="text-2xl font-bold">Hồ sơ tài khoản</h1>
      <dl className="grid grid-cols-2 gap-3">
        <dt>Tên tài khoản</dt><dd>{user.username}</dd>
        <dt>Họ tên</dt><dd>{user.fullName || "Chưa cung cấp"}</dd>
        <dt>Email</dt><dd>{user.email || "Chưa cung cấp"}</dd>
        <dt>Vai trò</dt><dd>{user.role}</dd>
        <dt>Google</dt><dd>{user.googleLinked ? "Đã liên kết" : "Chưa liên kết"}</dd>
      </dl>
      {providers.google && user.passwordLoginEnabled && !user.googleLinked && <GoogleLinkForm />}
      {user.role === "CLIENT" && <Link href="/bookings" className="font-semibold text-brand-primary">Lịch sử đặt vé</Link>}
    </section>
  </div>;
});
