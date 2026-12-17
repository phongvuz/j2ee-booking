import AdminShell from "@/components/admin/AdminShell";
import { requireSession } from "@/lib/session";

import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không mở được khu vực quản trị", async function AdminLayout({ children }: LayoutProps<"/admin">) {
  const { user } = await requireSession("/admin", ["ADMIN", "STAFF"]);
  return <AdminShell admin={{ fullName: user.fullName || user.username, phone: user.role }} role={user.role === "ADMIN" ? "ADMIN" : "STAFF"}>{children}</AdminShell>;
});
