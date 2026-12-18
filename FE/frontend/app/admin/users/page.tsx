import { ManagePage, ManageTable, inputClass } from "@/components/admin/ManagePage";
import { withPageErrors } from "@/components/PageError";
import OperationForm from "@/components/admin/OperationForm";
import { positiveInteger, tablePageSize } from "@/lib/query-params";
import { requireSession, type Account } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";

const roleLabels = { ADMIN: "Quản trị viên", CLIENT: "Khách hàng", STAFF: "Nhân viên bán vé" };

export default withPageErrors("Không tải được danh sách tài khoản", async function AdminUsersPage({ searchParams }: PageProps<"/admin/users">) {
  const { token } = await requireSession("/admin/users", ["ADMIN"]);
  const query = await searchParams;
  const page = positiveInteger(query.page, 1, 100000);
  const size = tablePageSize(query.limit);
  const users = await spring<SpringPage<Account>>("auth", `/api/admin/users?page=${page - 1}&size=${size}`, {}, token);
  return <ManagePage title="Quản lý tài khoản">
    <ManageTable columns={["Họ tên", "Tên đăng nhập", "Email", "Quyền", "Trạng thái", "Thao tác"]}
      result={users} pathname="/admin/users" itemLabel="tài khoản"
      empty={!users.content.length ? "Không có tài khoản." : undefined}>
      {users.content.map((user) => <tr key={user.id}>
        <td className="font-semibold text-gray-900">{user.fullName || "—"}</td>
        <td>{user.username}</td>
        <td>{user.email || "—"}</td>
        <td>{roleLabels[user.role]}</td>
        <td><span className={`inline-flex whitespace-nowrap rounded-full px-2.5 py-1 font-semibold ${user.status === "ACTIVE"
          ? "bg-emerald-100 text-emerald-800" : "bg-rose-100 text-rose-800"}`}>
          {user.status === "ACTIVE" ? "Hoạt động" : "Đã khóa"}
        </span></td>
        <td>{user.role !== "ADMIN" ? <div className="space-y-2">
          <details>
            <summary className="cursor-pointer whitespace-nowrap font-semibold text-brand-primary">Đổi quyền</summary>
            <OperationForm key={user.role} operation="role" ids={[user.id]} label="Lưu quyền" className="mt-3"
              confirm="Đổi quyền và yêu cầu tài khoản đăng nhập lại?">
              <label className="grid text-sm">Quyền
                <select name="role" defaultValue={user.role} className={inputClass}>
                  <option value="CLIENT">{roleLabels.CLIENT}</option><option value="STAFF">{roleLabels.STAFF}</option>
                </select>
              </label>
            </OperationForm>
          </details>
          <OperationForm key={user.status} operation="account-status" ids={[user.id]}
            label={user.status === "ACTIVE" ? "Khóa tài khoản" : "Mở khóa"}
            confirm={user.status === "ACTIVE" ? `Khóa tài khoản ${user.username} và thu hồi các phiên đăng nhập?` : `Mở khóa tài khoản ${user.username}?`}
            buttonClass={`whitespace-nowrap rounded border px-3 py-1.5 text-sm font-semibold disabled:opacity-60 ${user.status === "ACTIVE"
              ? "border-rose-200 text-rose-700 hover:bg-rose-50" : "border-emerald-200 text-emerald-800 hover:bg-emerald-50"}`}>
            <input type="hidden" name="status" value={user.status === "ACTIVE" ? "BLOCKED" : "ACTIVE"} />
          </OperationForm>
        </div> : "—"}</td>
      </tr>)}
    </ManageTable>
  </ManagePage>;
});
