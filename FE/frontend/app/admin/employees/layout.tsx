import { requireSession } from "@/lib/session";
export default async function ManagementLayout({ children }: { children: React.ReactNode }) {
  await requireSession("/admin/employees", ["ADMIN"]);
  return children;
}
