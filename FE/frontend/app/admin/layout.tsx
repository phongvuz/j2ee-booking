import AdminShell from "@/components/admin/AdminShell";
import { requireSession } from "@/lib/session";

export default async function AdminLayout({ children }: LayoutProps<"/admin">) {
  const { user } = await requireSession("/admin", ["ADMIN", "STAFF"]);
  return <AdminShell admin={{ fullName: user.fullName || user.username, phone: user.role }} role={user.role === "ADMIN" ? "ADMIN" : "STAFF"}>{children}</AdminShell>;
}
