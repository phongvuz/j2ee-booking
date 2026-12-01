import { ManagePage, cardClass, inputClass } from "@/components/admin/ManagePage";
import OperationForm from "@/components/admin/OperationForm";
import { positiveInteger } from "@/lib/query-params";
import { requireSession, type Account } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";

export default async function AdminUsersPage({ searchParams }: PageProps<"/admin/users">) {
  const { token } = await requireSession("/admin/users", ["ADMIN"]);
  const query = await searchParams;
  const page = positiveInteger(typeof query.page === "string" ? query.page : "", 1);
  const users = await spring<SpringPage<Account>>("auth", `/api/admin/users?page=${page - 1}&size=20`, {}, token);
  return <ManagePage title="Quản lý tài khoản" previous={page > 1 ? `?page=${page - 1}` : undefined}
    next={page < users.totalPages ? `?page=${page + 1}` : undefined}>
    <p className="text-sm text-slate-600">{users.totalElements} tài khoản. Tài khoản mới đăng ký có quyền khách hàng.</p>
    {users.content.map((user) => <article key={user.id} className={`${cardClass} flex flex-wrap items-start justify-between gap-4`}>
      <div><h2 className="font-bold">{user.fullName || user.username}</h2>
        <p className="text-sm text-slate-600">{user.username} · {user.email || "Chưa có email"}</p>
        <p className="mt-1 text-sm">{user.role} · {user.status === "ACTIVE" ? "Hoạt động" : "Đã khóa"}</p>
      </div>
      {user.role !== "ADMIN" && <OperationForm key={user.role} operation="role" ids={[user.id]} label="Lưu quyền"
        confirm="Đổi quyền và yêu cầu tài khoản đăng nhập lại?">
        <label className="mr-2 text-sm">Quyền
          <select name="role" defaultValue={user.role} className={`${inputClass} ml-2`}>
            <option value="CLIENT">Khách hàng</option><option value="STAFF">Nhân viên bán vé</option>
          </select>
        </label>
      </OperationForm>}
    </article>)}
  </ManagePage>;
}
