import { requireSession } from "@/lib/session";
import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không mở được trang quản lý xe", async function ManagementLayout({ children }: { children: React.ReactNode }) {
  await requireSession("/admin/buses", ["ADMIN"]);
  return children;
});
