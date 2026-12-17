import { requireSession } from "@/lib/session";
import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không mở được trang quản lý chuyến xe", async function ManagementLayout({ children }: { children: React.ReactNode }) {
  await requireSession("/admin/trips", ["ADMIN"]);
  return children;
});
