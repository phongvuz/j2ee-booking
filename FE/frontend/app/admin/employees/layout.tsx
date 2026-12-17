import { requireSession } from "@/lib/session";
import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không mở được trang quản lý nhân sự", async function ManagementLayout({ children }: { children: React.ReactNode }) {
  await requireSession("/admin/employees", ["ADMIN"]);
  return children;
});
