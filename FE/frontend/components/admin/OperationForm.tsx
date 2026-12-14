"use client";

import { useRouter } from "next/navigation";
import { useRef, useState, type FormEvent, type ReactNode } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";
import { useToast } from "@/components/admin/Toast";

export default function OperationForm({ operation, ids, label, children, confirm, className, buttonClass }: {
  operation: string; ids?: (string | number)[]; label: string; children?: ReactNode;
  confirm?: string; className?: string; buttonClass?: string;
}) {
  const router = useRouter();
  const { success, error: toastError } = useToast();
  const active = useRef(false);
  const [pending, setPending] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (active.current || confirm && !window.confirm(confirm)) return;
    const form = event.currentTarget;
    active.current = true;
    setPending(true);
    try {
      await requestJson("/api/operations", { method: "POST",
        body: JSON.stringify({ operation, ids, fields: Object.fromEntries(new FormData(form)) }),
      });
      form.reset();
      success("Đã lưu.", label);
      router.refresh();
    } catch (error) {
      toastError(getErrorMessage(error), label);
    } finally { active.current = false; setPending(false); }
  }
  return <form onSubmit={submit} noValidate className={className ?? "space-y-2"}>
    <fieldset disabled={pending} className="space-y-2">
      {children}
      <button className={buttonClass ?? "rounded bg-brand-primary px-3 py-2 text-sm font-semibold text-white disabled:opacity-60"}>
        {pending ? "Đang lưu…" : label}
      </button>
    </fieldset>
  </form>;
}
