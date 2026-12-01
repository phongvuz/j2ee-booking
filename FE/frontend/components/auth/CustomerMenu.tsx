import AuthLink from "./AuthLink";
import CustomerDropdown from "./CustomerDropdown";
import type { Role } from "@/lib/session";

export default function CustomerMenu({ role }: { role?: Role }) {
  if (role) return <CustomerDropdown role={role} />;
  return (
    <div className="flex items-center gap-3">
      <AuthLink
        mode="login"
        className="text-sm font-medium text-slate-600 hover:text-brand-primary transition-colors"
      >
        Đăng nhập
      </AuthLink>
      <AuthLink
        mode="register"
        className="bg-brand-primary hover:bg-brand-dark text-white text-sm font-medium py-2 px-5 rounded-full transition-all shadow-sm hover:shadow"
      >
        Đăng ký
      </AuthLink>
    </div>
  );
}
