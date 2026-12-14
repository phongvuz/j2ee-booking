import type { ReactNode } from "react";
import { EmployeePagination } from "@/components/admin/employees/EmployeePagination";
import type { SpringPage } from "@/lib/spring";

export const inputClass = "rounded-lg border border-slate-300 bg-white px-3 py-2";
export const buttonClass = "rounded-lg bg-brand-primary px-4 py-2 font-semibold text-white hover:bg-brand-dark disabled:opacity-60";
export const cardClass = "space-y-3 rounded-xl border border-slate-200 bg-white p-5";

export function ManageTable({ columns, empty, children, result, pathname, filters, itemLabel }: {
  columns: string[]; empty?: string; children: ReactNode;
  result: Pick<SpringPage<unknown>, "page" | "size" | "totalElements" | "totalPages">;
  pathname: string; filters?: Record<string, string | undefined>; itemLabel: string;
}) {
  return <div className="overflow-hidden rounded-xl border border-gray-200 bg-white shadow-2xs">
    <div className="overflow-x-auto"><table className="w-full text-left text-xs text-gray-700">
      <thead className="border-b border-gray-200 bg-gray-50 text-gray-500 uppercase tracking-wider">
        <tr>{columns.map((column) => <th key={column} scope="col" className="whitespace-nowrap px-5 py-3.5 font-semibold">{column}</th>)}</tr>
      </thead>
      <tbody className="divide-y divide-gray-100 [&_td]:px-5 [&_td]:py-3.5 [&_td]:align-top [&_tr:hover]:bg-gray-50/80">
        {empty ? <tr><td colSpan={columns.length} className="text-center text-sm text-gray-500">{empty}</td></tr> : children}
      </tbody>
    </table></div>
    <EmployeePagination pagination={{ page: result.page + 1, limit: result.size, total: result.totalElements, totalPages: result.totalPages }}
      route={{ pathname, filters }} itemLabel={itemLabel} />
  </div>;
}

export function ManagePage({ title, filters, children }: {
  title: string; filters?: ReactNode; children: ReactNode;
}) {
  return <div className="space-y-5 pb-10">
    <h1 className="text-2xl font-bold">{title}</h1>
    {filters}
    {children}
  </div>;
}
