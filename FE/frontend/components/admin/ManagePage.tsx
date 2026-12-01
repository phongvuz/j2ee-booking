import Link from "next/link";
import type { ReactNode } from "react";

export const inputClass = "rounded-lg border border-slate-300 bg-white px-3 py-2";
export const buttonClass = "rounded-lg bg-brand-primary px-4 py-2 font-semibold text-white hover:bg-brand-dark disabled:opacity-60";
export const cardClass = "space-y-3 rounded-xl border border-slate-200 bg-white p-5";

export function ManagePage({ title, filters, children, previous, next }: {
  title: string; filters?: ReactNode; children: ReactNode; previous?: string; next?: string;
}) {
  return <div className="space-y-5 pb-10">
    <h1 className="text-2xl font-bold">{title}</h1>
    {filters}
    {children}
    {(previous || next) && <nav aria-label="Phân trang" className="flex gap-4 font-semibold text-brand-primary">
      {previous && <Link href={previous}>Trang trước</Link>}
      {next && <Link href={next}>Trang sau</Link>}
    </nav>}
  </div>;
}
